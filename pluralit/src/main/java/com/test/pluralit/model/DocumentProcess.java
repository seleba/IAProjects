package com.test.pluralit.model;

import com.test.pluralit.enums.ProcessState;
import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Entity
@Table(name = "document_process")
@Data
public class DocumentProcess {

    @Id
    private String id;

    private String folder;

    @Enumerated(EnumType.STRING)
    private ProcessState state;

    private Instant createdAt;
    private Instant updatedAt;

    private int totalFiles;
    private int processedFiles;

    private long wordCount;
    private long lineCount;
    private long charCount;

    @Lob
    @Column(length = 10000)
    private String topWordsJson; // small JSON like [{"word":"the","count":10},...]

    @Lob
    @Column(length = 10000)
    private String summary;

    @Lob
    @Column(length = 20000)
    private String activityLog; // newline-separated log entries

    public DocumentProcess() {}

    // getters and setters (omitted for brevity in this snippet)
    // Use your IDE to generate or keep them here in full code
    // Provide all standard getters/setters for the fields
    // (To keep answer concise, they're not expanded here.)
    // Convenience methods:
    public void appendLog(String entry) {
        String e = Instant.now().toString() + " - " + entry + "\n";
        if (this.activityLog == null) this.activityLog = e; else this.activityLog += e;
        this.updatedAt = Instant.now();
    }
}