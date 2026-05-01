package com.test.pluralit.service;

import com.test.pluralit.enums.ProcessState;
import com.test.pluralit.model.DocumentProcess;
import com.test.pluralit.repository.ProcessRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.stubbing.Answer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentProcessingServiceTest {

    private final Map<String, DocumentProcess> store = new ConcurrentHashMap<>();

    private ProcessRepository makeMockRepo() {
        ProcessRepository repo = mock(ProcessRepository.class);

        // save should store into in-memory map and return entity
        doAnswer((Answer<DocumentProcess>) inv -> {
            DocumentProcess p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId(UUID.randomUUID().toString());
            }
            store.put(p.getId(), p);
            return p;
        }).when(repo).save(any(DocumentProcess.class));

        when(repo.findAll()).thenAnswer(inv -> new ArrayList<>(store.values()));

        when(repo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            DocumentProcess p = store.get(id);
            return Optional.ofNullable(p);
        });

        return repo;
    }

    @AfterEach
    void cleanup() {
        store.clear();
    }

    @Test
    void startProcess_invalidFolder_throws() {
        ProcessRepository repo = makeMockRepo();
        DocumentProcessingService svc = new DocumentProcessingService(repo, 2);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> svc.startProcess("non/existent/path"));
        assertTrue(ex.getMessage().contains("does not exist"));
    }

    @Test
    void startProcess_completes_processing(@TempDir Path tempDir) throws Exception {
        // create two small txt files
        Path f1 = tempDir.resolve("a.txt");
        Path f2 = tempDir.resolve("b.txt");
        Files.writeString(f1, "Hello world\nSecond line");
        Files.writeString(f2, "Another file\nMore content");

        ProcessRepository repo = makeMockRepo();
        DocumentProcessingService svc = new DocumentProcessingService(repo, 2);

        DocumentProcess proc = svc.startProcess(tempDir.toString());
        assertNotNull(proc.getId());
        // wait for completion (timeout 5s)
        waitForState(proc.getId(), ProcessState.COMPLETED, 5000);

        DocumentProcess finalP = store.get(proc.getId());
        assertEquals(ProcessState.COMPLETED, finalP.getState());
        assertTrue(finalP.getWordCount() > 0);
        assertTrue(finalP.getTopWordsJson() != null && finalP.getTopWordsJson().startsWith("["));
        assertTrue(finalP.getSummary() != null && finalP.getSummary().length() > 0);
        assertTrue(finalP.getActivityLog().stream().anyMatch(s -> s.contains("Processing completed successfully")));
    }

    @Test
    void stop_request_stops_processing(@TempDir Path tempDir) throws Exception {
        // create many small files to allow time to stop
        for (int i = 0; i < 20; i++) {
            Files.writeString(tempDir.resolve("f" + i + ".txt"), "line1\nline2\nline3");
        }

        ProcessRepository repo = makeMockRepo();
        // small batch size to make processing slower
        DocumentProcessingService svc = new DocumentProcessingService(repo, 1);

        DocumentProcess proc = svc.startProcess(tempDir.toString());
        assertNotNull(proc.getId());
        // give it some time to start
        Thread.sleep(200);
        svc.stop(proc.getId());

        waitForState(proc.getId(), ProcessState.STOPPED, 5000);

        DocumentProcess finalP = store.get(proc.getId());
        assertEquals(ProcessState.STOPPED, finalP.getState());
        assertTrue(finalP.getActivityLog().stream().anyMatch(s -> s.contains("Process stopped by user") || s.contains("Cancellation requested")));
    }

    @Test
    void saveIntermediateResults_sets_top_and_summary() {
        ProcessRepository repo = makeMockRepo();
        DocumentProcessingService svc = new DocumentProcessingService(repo, 5);

        DocumentProcess p = new DocumentProcess();
        p.setId("x");
        p.setCreatedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        p.setFolder("/tmp");
        p.setState(ProcessState.RUNNING);

        Map<String, Long> freq = new HashMap<>();
        freq.put("apple", 5L);
        freq.put("banana", 3L);
        freq.put("orange", 2L);
        freq.put("pear", 1L);

        List<String> snippets = Arrays.asList("One", "Two", "Three", "Four");

        // call protected method from same package
        svc.saveIntermediateResults(p, freq, snippets);

        assertNotNull(p.getTopWordsJson());
        assertTrue(p.getTopWordsJson().contains("\"apple\""));
        assertEquals("One ... Two ... Three", p.getSummary());
    }

    @Test
    void listAll_and_get_return_saved_entries() {
        ProcessRepository repo = makeMockRepo();
        DocumentProcessingService svc = new DocumentProcessingService(repo, 2);

        DocumentProcess p = new DocumentProcess();
        p.setId("id1");
        p.setFolder("/tmp");
        p.setCreatedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        p.setState(ProcessState.PENDING);
        repo.save(p);

        List<DocumentProcess> all = svc.listAll();
        assertEquals(1, all.size());

        Optional<DocumentProcess> opt = svc.get("id1");
        assertTrue(opt.isPresent());
        assertEquals("id1", opt.get().getId());
    }

    // helper
    private void waitForState(String id, ProcessState expected, long timeoutMs) throws InterruptedException {
        long start = System.currentTimeMillis();
        while (System.currentTimeMillis() - start < timeoutMs) {
            DocumentProcess p = store.get(id);
            if (p != null && p.getState() == expected) return;
            Thread.sleep(100);
        }
        fail("Timeout waiting for state " + expected);
    }
}