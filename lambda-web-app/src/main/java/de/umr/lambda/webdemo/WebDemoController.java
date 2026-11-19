package de.umr.lambda.webdemo;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


@RestController
@RequestMapping("/api")
public class WebDemoController {

    private static final Logger log = LoggerFactory.getLogger(WebDemoController.class);

    private final WebDemoEngine engine;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public WebDemoController(WebDemoEngine engine) {
        this.engine = engine;
    }

    private static Map<String, Object> ok(String message) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("ok", true);
        answer.put("message", message);
        return answer;
    }


    @GetMapping("/status")
    public Map<String, Object> status() {
        return engine.status();
    }

    @GetMapping("/streams")
    public List<Map<String, Object>> streams() {
        return engine.streams();
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events(@RequestParam String stream,
                                            @RequestParam(defaultValue = "25") int limit)
            throws IOException {
        return engine.events(stream, limit);
    }

    @GetMapping("/subscriptions")
    public List<Map<String, Object>> subscriptions() {
        return engine.subscriptions();
    }


    @GetMapping("/sink")
    public Map<String, Object> sink(@RequestParam String tag) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("tag", tag.toUpperCase());
        answer.put("url", engine.resultUrl(tag));
        return answer;
    }

    @PostMapping("/label")
    public Map<String, Object> label(@RequestBody Map<String, String> body) {
        engine.label(body.get("tag"), body.get("label"));
        return ok("Noted.");
    }


    @PostMapping("/results/{tag}")
    public void receiveResult(@PathVariable String tag, @RequestBody Map<String, Object> body) {
        log.debug("Result delivered for '{}'.", tag);
        engine.onResult(tag, body);
    }


    @PostMapping("/sample/load")
    public Map<String, Object> loadSample() throws Exception {
        engine.loadSampleWorkload();
        return ok("Sample card workload loaded.");
    }

    @PostMapping("/start")
    public Map<String, Object> start(@RequestParam(defaultValue = "50") int rate) throws Exception {
        engine.start(rate);
        return ok("Scenario running at about " + rate + " events per second.");
    }

    @PostMapping("/stop")
    public Map<String, Object> stop() {
        engine.stop();
        return ok("Scenario stopped.");
    }

    @PostMapping("/inject")
    public Map<String, Object> inject(@RequestParam String kind,
                                      @RequestParam(defaultValue = "7") int cardId) throws Exception {
        switch (kind) {
            case "big": engine.injectBigWithdrawal(cardId); break;
            case "burst": engine.injectBurst(cardId); break;
            case "pin": engine.injectPinStreak(cardId); break;
            default: throw new IllegalArgumentException("Unknown injection: " + kind);
        }
        engine.awaitApplied();
        return ok("Injected " + kind + " for card " + cardId + ".");
    }

    // ------------------------------------------------------------------ live results

    @GetMapping(value = "/alerts", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter alerts() {
        SseEmitter emitter = new SseEmitter(0L);
        WebDemoEngine.AlertListener listener = alert -> {
            try {
                emitter.send(SseEmitter.event().name("alert").data(
                        objectMapper.writeValueAsString(alert), MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                throw new IllegalStateException("subscriber is gone", e);
            }
        };
        engine.addListener(listener);
        emitter.onCompletion(() -> engine.removeListener(listener));
        emitter.onTimeout(() -> engine.removeListener(listener));
        emitter.onError(e -> engine.removeListener(listener));
        log.info("A browser attached to the alert feed.");
        return emitter;
    }
}
