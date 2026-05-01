package com.test.pluralit.service;

import com.test.pluralit.enums.ProcessState;
import com.test.pluralit.model.DocumentProcess;
import com.test.pluralit.repository.ProcessRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class DocumentProcessingService {

    private final ProcessRepository repo;
    private final ThreadPoolTaskExecutor executor;
    private final Map<String, Future<?>> running = new ConcurrentHashMap<>();
    private final Map<String, AtomicBoolean> cancelFlags = new ConcurrentHashMap<>();
    private final int batchSize;

    public DocumentProcessingService(ProcessRepository repo,
                                     @Value("${processing.batch-size:5}") int batchSize) {
        this.repo = repo;
        this.batchSize = batchSize;
        this.executor = new ThreadPoolTaskExecutor();
        this.executor.setCorePoolSize(4);
        this.executor.setMaxPoolSize(10);
        this.executor.setQueueCapacity(50);
        this.executor.setThreadNamePrefix("doc-processor-");
        this.executor.initialize();
    }

    public DocumentProcess startProcess(String folderPath) {
        Path folder = Paths.get(folderPath);
        if (!Files.exists(folder) || !Files.isDirectory(folder)) {
            throw new IllegalArgumentException("Folder does not exist or is not a directory: " + folderPath);
        }

        DocumentProcess proc = new DocumentProcess();
        proc.setId(UUID.randomUUID().toString());
        proc.setFolder(folderPath);
        proc.setState(ProcessState.PENDING);
        proc.setCreatedAt(Instant.now());
        proc.setUpdatedAt(Instant.now());
        proc.appendLog("Process created");
        repo.save(proc);

        AtomicBoolean cancel = new AtomicBoolean(false);
        cancelFlags.put(proc.getId(), cancel);

        Future<?> f = executor.submit(() -> runProcessing(proc.getId()));
        running.put(proc.getId(), f);

        return proc;
    }

    public List<DocumentProcess> listAll() {
        return repo.findAll();
    }

    public Optional<DocumentProcess> get(String id) {
        return repo.findById(id);
    }

    @Transactional
    public void stop(String id) {
        AtomicBoolean flag = cancelFlags.get(id);
        if (flag != null) {
            flag.set(true);
        }
        Future<?> f = running.get(id);
        if (f != null) {
            f.cancel(true);
        }
        repo.findById(id).ifPresent(p -> {
            p.setState(ProcessState.STOPPED);
            p.appendLog("Process stopped by user");
            p.setUpdatedAt(Instant.now());
            repo.save(p);
        });
        running.remove(id);
        cancelFlags.remove(id);
    }

    private void runProcessing(String id) {
        DocumentProcess process = repo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Process not found: " + id));
        process.setState(ProcessState.RUNNING);
        process.appendLog("Processing started");
        process.setUpdatedAt(Instant.now());
        repo.save(process);

        AtomicBoolean cancel = cancelFlags.get(id);
        try {
            Path folder = Paths.get(process.getFolder());

            List<Path> files;
            try (Stream<Path> stream = Files.list(folder)) {
                files = stream
                        .filter(p -> Files.isRegularFile(p) && p.toString().toLowerCase().endsWith(".txt"))
                        .collect(Collectors.toList());
            }

            process.setTotalFiles(files.size());
            process.appendLog("Found " + files.size() + " text files");
            process.setUpdatedAt(Instant.now());
            repo.save(process);

            Map<String, Long> freq = new HashMap<>();
            long totalWords = 0;
            long totalLines = 0;
            long totalChars = 0;
            List<String> summarySnippets = new ArrayList<>();

            for (int i = 0; i < files.size(); i += batchSize) {
                if (cancel != null && cancel.get()) {
                    process.appendLog("Cancellation requested");
                    process.setState(ProcessState.STOPPED);
                    process.setUpdatedAt(Instant.now());
                    repo.save(process);
                    running.remove(id);
                    cancelFlags.remove(id);
                    return;
                }

                int end = Math.min(i + batchSize, files.size());
                List<Path> batch = files.subList(i, end);
                process.appendLog("Processing batch " + (i / batchSize + 1) + " with " + batch.size() + " files");
                for (Path file : batch) {
                    try (BufferedReader br = Files.newBufferedReader(file)) {
                        String line;
                        int lineCountPerFile = 0;
                        StringBuilder firstLines = new StringBuilder();
                        while ((line = br.readLine()) != null) {
                            if (lineCountPerFile < 2) {
                                if (firstLines.length() > 0) firstLines.append(" ");
                                firstLines.append(line.trim());
                            }
                            lineCountPerFile++;
                            totalLines++;
                            totalChars += line.length() + 1;
                            String[] tokens = line.split("\\W+");
                            for (String t : tokens) {
                                if (t == null || t.isBlank()) continue;
                                String w = t.toLowerCase(Locale.ROOT);
                                freq.merge(w, 1L, Long::sum);
                                totalWords++;
                            }
                        }
                        if (firstLines.length() > 0) summarySnippets.add(firstLines.toString());
                    } catch (IOException ex) {
                        process.appendLog("Failed to read file " + file.getFileName() + ": " + ex.getMessage());
                    }
                    process.setProcessedFiles(process.getProcessedFiles() + 1);
                }
                // Save progress after each batch
                process.setWordCount(totalWords);
                process.setLineCount(totalLines);
                process.setCharCount(totalChars);
                process.appendLog("Batch complete. Processed files: " + process.getProcessedFiles());
                saveIntermediateResults(process, freq, summarySnippets);

                // small pause to allow responsiveness (not simulated processing)
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    process.appendLog("Processing interrupted");
                    process.setState(ProcessState.STOPPED);
                    process.setUpdatedAt(Instant.now());
                    repo.save(process);
                    return;
                }
            }

            // finalize top words and summary
            List<Map.Entry<String, Long>> top = freq.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .limit(20)
                    .collect(Collectors.toList());

            String topJson = top.stream()
                    .map(e -> String.format("{\"word\":\"%s\",\"count\":%d}", e.getKey(), e.getValue()))
                    .collect(Collectors.joining(",", "[", "]"));

            String summary = summarySnippets.stream().limit(5).collect(Collectors.joining(" ... "));

            process.setWordCount(totalWords);
            process.setLineCount(totalLines);
            process.setCharCount(totalChars);
            process.setTopWordsJson(topJson);
            process.setSummary(summary);
            process.setState(ProcessState.COMPLETED);
            process.appendLog("Processing completed successfully");
            process.setUpdatedAt(Instant.now());
            repo.save(process);
        } catch (Exception ex) {
            process.setState(ProcessState.FAILED);
            process.appendLog("Processing failed: " + ex.getMessage());
            process.setUpdatedAt(Instant.now());
            repo.save(process);
        } finally {
            running.remove(id);
            cancelFlags.remove(id);
        }
    }

    @Transactional
    protected void saveIntermediateResults(DocumentProcess process, Map<String, Long> freq, List<String> summarySnippets) {
        List<Map.Entry<String, Long>> top = freq.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(10)
                .collect(Collectors.toList());
        String topJson = top.stream()
                .map(e -> String.format("{\"word\":\"%s\",\"count\":%d}", e.getKey(), e.getValue()))
                .collect(Collectors.joining(",", "[", "]"));
        process.setTopWordsJson(topJson);
        process.setSummary(summarySnippets.stream().limit(3).collect(Collectors.joining(" ... ")));
        process.setUpdatedAt(Instant.now());
        repo.save(process);
    }
}
