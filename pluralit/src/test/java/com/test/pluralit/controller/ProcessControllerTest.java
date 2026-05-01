package com.test.pluralit.controller;

import com.test.pluralit.model.DocumentProcess;
import com.test.pluralit.service.DocumentProcessingService;
import com.test.pluralit.enums.ProcessState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProcessControllerTest {

    private MockMvc mvc;
    private DocumentProcessingService service;
    private ProcessController controller;

    @BeforeEach
    void setup() {
        service = mock(DocumentProcessingService.class);
        controller = new ProcessController(service);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void start_success_returns_process_in_body() throws Exception {
        DocumentProcess p = new DocumentProcess();
        p.setId("proc-1");
        when(service.startProcess("/tmp")).thenReturn(p);

        mvc.perform(post("/process/start").param("folder", "/tmp"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.process.id").value("proc-1"));

        verify(service).startProcess("/tmp");
    }

    @Test
    void start_badRequest_when_service_throws_illegalArgument() throws Exception {
        when(service.startProcess("bad")).thenThrow(new IllegalArgumentException("invalid folder"));

        mvc.perform(post("/process/start").param("folder", "bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid folder"));

        verify(service).startProcess("bad");
    }

    @Test
    void start_serverError_on_unexpected_exception() throws Exception {
        when(service.startProcess("boom")).thenThrow(new RuntimeException("boom"));

        mvc.perform(post("/process/start").param("folder", "boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("boom"));

        verify(service).startProcess("boom");
    }

    @Test
    void stop_notFound_when_missing() throws Exception {
        when(service.get("missing")).thenReturn(Optional.empty());

        mvc.perform(post("/process/stop/missing"))
                .andExpect(status().isNotFound());

        verify(service).get("missing");
        verify(service, never()).stop(anyString());
    }

    @Test
    void stop_success_calls_stop_and_returns_status() throws Exception {
        DocumentProcess p = new DocumentProcess();
        p.setId("s1");
        when(service.get("s1")).thenReturn(Optional.of(p));

        mvc.perform(post("/process/stop/s1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("stopping"))
                .andExpect(jsonPath("$.processId").value("s1"));

        verify(service).stop("s1");
    }

    @Test
    void status_found_and_notFound() throws Exception {
        DocumentProcess p = new DocumentProcess();
        p.setId("st1");
        p.setState(ProcessState.RUNNING);
        when(service.get("st1")).thenReturn(Optional.of(p));
        when(service.get("none")).thenReturn(Optional.empty());

        mvc.perform(get("/process/status/st1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("st1"))
                .andExpect(jsonPath("$.state").value("RUNNING"));

        mvc.perform(get("/process/status/none"))
                .andExpect(status().isNotFound());
    }

    @Test
    void list_returns_all_processes() throws Exception {
        DocumentProcess a = new DocumentProcess(); a.setId("a");
        DocumentProcess b = new DocumentProcess(); b.setId("b");
        List<DocumentProcess> list = Arrays.asList(a, b);
        when(service.listAll()).thenReturn(list);

        mvc.perform(get("/process/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", is(2)))
                .andExpect(jsonPath("$[0].id", anyOf(is("a"), is("b"))));

        verify(service).listAll();
    }

    @Test
    void results_notFound_and_found() throws Exception {
        when(service.get("no")).thenReturn(Optional.empty());

        mvc.perform(get("/process/results/no"))
                .andExpect(status().isNotFound());

        DocumentProcess p = new DocumentProcess();
        p.setId("r1");
        p.setState(ProcessState.COMPLETED);
        p.setWordCount(42L);
        p.setLineCount(7L);
        p.setCharCount(200L);
        p.setTopWordsJson("[{\"word\":\"a\",\"count\":10}]");
        p.setSummary("summary text");
        p.setActivityLog(String.valueOf(Arrays.asList("log1", "log2")));

        when(service.get("r1")).thenReturn(Optional.of(p));

        mvc.perform(get("/process/results/r1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processId").value("r1"))
                .andExpect(jsonPath("$.state").value("COMPLETED"))
                .andExpect(jsonPath("$.wordCount").value(42))
                .andExpect(jsonPath("$.topWords", startsWith("[")))
                .andExpect(jsonPath("$.summary").value("summary text"))
                .andExpect(jsonPath("$.logs", hasSize(2)));

        verify(service, times(2)).get(anyString());
    }

    @Test
    void help_returns_endpoints_map() throws Exception {
        mvc.perform(get("/process/help"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endpoints['POST /process/start?folder={path}']", containsString("Start process")))
                .andExpect(jsonPath("$.endpoints['GET /process/list']", containsString("List processes")));
    }
}
