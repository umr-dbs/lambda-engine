package de.umr.lambda.webdemo;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.event.Event;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.lambda.rest.engine.ChronicleEngine;
import de.umr.lambda.rest.engine.JEPCEngine;
import de.umr.lambda.rest.engine.QueueBasedTransactionalEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;


public class WebDemoEngine implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(WebDemoEngine.class);

    public static final long MAX_SAFE_VALUE = 60_000L;

    public static final int TXN_WITHDRAWAL = 1;
    public static final int TXN_DEPOSIT = 2;
    public static final int TXN_TRANSFER = 3;
    public static final int TXN_PIN_FAILURE = 9;

    private static final String CARD_STREAM = "CARD_EVENTS";
    private static final EventSchema CARD_SCHEMA = new EventSchema(
            new Attribute("cardId", Attribute.DataType.INTEGER),
            new Attribute("txnType", Attribute.DataType.INTEGER),
            new Attribute("amount", Attribute.DataType.LONG));

    private static final String MATCH_CARDS = "MATCH(cardId:INTEGER, txnType:INTEGER, amount:LONG)";

    private static final List<String[]> SAMPLE_SUBSCRIPTIONS = Arrays.asList(
            new String[]{"BIG_WITHDRAWAL", "A single withdrawal over 5 000",
                    "SELECT * FROM " + MATCH_CARDS + " WHERE txnType = " + TXN_WITHDRAWAL
                            + " AND amount > 5000"},
            new String[]{"SPENDING_BURST", "Over 20 000 withdrawn by one card within a second",
                    "SELECT * FROM (SELECT cardId, SUM(amount) AS total FROM " + MATCH_CARDS
                            + " WHERE txnType = " + TXN_WITHDRAWAL
                            + " GROUP BY cardId WINDOW(TIME 1000 MILLISECONDS)) AS INNER"
                            + " WHERE total > 20000"},
            new String[]{"PIN_STREAK", "Three wrong PINs in a row on the same card",
                    "SELECT cardId FROM " + MATCH_CARDS
                            + " MATCH_RECOGNIZE(MEASURES A.cardId AS cardId PATTERN A B C"
                            + " DEFINE A AS txnType = " + TXN_PIN_FAILURE
                            + ", B AS txnType = " + TXN_PIN_FAILURE
                            + ", C AS txnType = " + TXN_PIN_FAILURE
                            + " PARTITION BY cardId WITHIN 5000 MILLISECONDS)"});

    public interface AlertListener {
        void onAlert(Map<String, Object> alert);
    }

    private final Path rootDir;
    private final ChronicleEngine chronicleEngine;
    private final JEPCEngine jepcEngine;
    private final QueueBasedTransactionalEngine engine;
    private final String resultUrlPrefix;

    private final List<AlertListener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, String> subscriptionLabels = new LinkedHashMap<>();
    private final ScheduledExecutorService scenario =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "web-demo-scenario");
                t.setDaemon(true);
                return t;
            });
    private ScheduledFuture<?> running;

    private final Random random = new Random(42);
    private final AtomicLong produced = new AtomicLong();
    private final AtomicLong alerts = new AtomicLong();
    private final int cards;
    private boolean sampleLoaded;

    public WebDemoEngine(String directory, int cards, boolean loadSample, int port,
                         ChronicleEngine chronicleEngine, JEPCEngine jepcEngine,
                         QueueBasedTransactionalEngine engine) throws Exception {
        this.rootDir = Paths.get(directory);
        this.cards = cards;
        this.chronicleEngine = chronicleEngine;
        this.jepcEngine = jepcEngine;
        this.engine = engine;
        this.resultUrlPrefix = "http://localhost:" + port + "/api/results/";

        if (loadSample)
            loadSampleWorkload();
        log.info("Console ready in '{}'. Results are delivered to '{}<tag>'.",
                rootDir.toAbsolutePath(), resultUrlPrefix);
    }

    public String resultUrl(String tag) {
        return resultUrlPrefix + tag.toUpperCase();
    }


    private static String describe(EventSchema schema) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < schema.getNumAttributes(); i++) {
            if (i > 0)
                text.append(", ");
            text.append(schema.getAttribute(i).getName()).append(':')
                    .append(schema.getAttribute(i).getType().name());
        }
        return text.toString();
    }


    public List<Map<String, Object>> streams() {
        List<Map<String, Object>> all = new ArrayList<>();
        for (String name : chronicleEngine.getStreamNames()) {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("name", name);
            info.put("index", chronicleEngine.getClusteredIndexName(name).orElse(""));
            try {
                info.put("schema", describe(chronicleEngine.getSchema(name)));
            } catch (RuntimeException e) {
                info.put("schema", "?");
            }
            info.put("kind", kindOf(name));
            all.add(info);
        }
        all.sort((a, b) -> String.valueOf(a.get("name")).compareTo(String.valueOf(b.get("name"))));
        return all;
    }

    private String kindOf(String name) {
        if (jepcEngine.getQueries().containsKey(name)
                || chronicleEngine.streamExists("CONTRIBUTE_" + name))
            return "result";
        if (name.startsWith("CONTRIBUTE_") || name.startsWith("ADJUST_")
                || name.equals("ALLSTREAMS") || name.equals("CONSUMERQUERIES"))
            return "bookkeeping";
        return "input";
    }

    public List<Map<String, Object>> events(String streamName, int limit) throws IOException {
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Cursor<Event> cursor = chronicleEngine.queryStreamInRange(
                streamName.toUpperCase(), Long.MIN_VALUE, Long.MAX_VALUE)) {
            cursor.open();
            while (cursor.hasNext())
                rows.add(describe(cursor.next(), isResultStream(streamName)));
        }
        Collections.reverse(rows);
        return rows.subList(0, Math.min(limit, rows.size()));
    }

    private boolean isResultStream(String streamName) {
        return jepcEngine.getQueries().containsKey(streamName.toUpperCase());
    }

    private static Map<String, Object> describe(Event event, boolean resultStream) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("systemTime", event.getStartingSystemTime());
        row.put("applicationTime", event.getT1());
        int attributes = event.getNumberOfAttributes() - (resultStream ? 2 : 0);
        List<Object> payload = new ArrayList<>();
        for (int i = 0; i < attributes; i++)
            payload.add(event.get(i));
        row.put("payload", payload);
        if (resultStream) {
            row.put("provenanceStart", event.get(event.getNumberOfAttributes() - 2, Long.class));
            row.put("provenanceEnd", event.get(event.getNumberOfAttributes() - 1, Long.class));
        }
        return row;
    }

    public List<Map<String, Object>> subscriptions() {
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map.Entry<String, String> entry : jepcEngine.getQueries().entrySet()) {
            Map<String, Object> info = new LinkedHashMap<>();
            String tag = entry.getKey();
            info.put("tag", tag);
            info.put("query", entry.getValue());
            info.put("label", subscriptionLabels.getOrDefault(tag, ""));
            Set<String> urls = jepcEngine.getSubscriberUrls(tag);
            info.put("resultUrl", String.join(", ", urls));
            info.put("ownSink", urls.contains(resultUrl(tag)));
            try {
                info.put("sources", new ArrayList<>(jepcEngine.getContributingStreamsForTag(tag)));
            } catch (RuntimeException e) {
                info.put("sources", Collections.emptyList());
            }
            all.add(info);
        }
        return all;
    }



    @SuppressWarnings("unchecked")
    public void onResult(String tag, Map<String, Object> body) {
        Object events = body.get("events");
        if (!(events instanceof List)) {
            log.warn("Result for '{}' carried no events: {}", tag, body);
            return;
        }
        for (Object element : (List<Object>) events) {
            if (!(element instanceof Map))
                continue;
            Map<String, Object> event = (Map<String, Object>) element;

            List<Object> payload = new ArrayList<>();
            for (Map.Entry<String, Object> attribute : event.entrySet())
                if (!isTimeField(attribute.getKey()))
                    payload.add(attribute.getValue());

            Map<String, Object> alert = new LinkedHashMap<>();
            alert.put("tag", tag.toUpperCase());
            alert.put("systemTime", event.getOrDefault("systemTime", -1L));
            alert.put("applicationTime", event.getOrDefault("tstart", -1L));
            alert.put("payload", payload);

            alerts.incrementAndGet();
            for (AlertListener listener : listeners) {
                try {
                    listener.onAlert(alert);
                } catch (RuntimeException e) {
                    listeners.remove(listener);
                }
            }
        }
    }

    private static boolean isTimeField(String key) {
        return "tstart".equalsIgnoreCase(key) || "tend".equalsIgnoreCase(key)
                || "systemTime".equalsIgnoreCase(key);
    }

    public void addListener(AlertListener listener) {
        listeners.add(listener);
    }

    public void removeListener(AlertListener listener) {
        listeners.remove(listener);
    }


    public synchronized void loadSampleWorkload() throws Exception {
        if (sampleLoaded)
            return;
        if (!chronicleEngine.streamExists(CARD_STREAM))
            engine.registerStream(CARD_STREAM, CARD_SCHEMA);
        for (String[] subscription : SAMPLE_SUBSCRIPTIONS) {
            String tag = subscription[0];
            subscriptionLabels.put(tag, subscription[1]);
            if (jepcEngine.queryExists(tag))
                continue;
            if (chronicleEngine.streamExists(tag)) {
                log.warn("Sample subscription '{}' cannot be restored: its result stream exists "
                        + "but its query does not. Remove the stream to recreate it.", tag);
                continue;
            }
            engine.subscribe(tag, subscription[2], resultUrl(tag));
        }
        sampleLoaded = true;
        log.info("Sample workload loaded.");
    }

    /** Remembers what a subscription is for, so the pages can show something friendlier than the query. */
    public void label(String tag, String label) {
        if (label != null && !label.trim().isEmpty())
            subscriptionLabels.put(tag.toUpperCase(), label.trim());
    }

    public synchronized boolean isRunning() {
        return running != null && !running.isCancelled();
    }

    public synchronized void start(int eventsPerSecond) throws Exception {
        loadSampleWorkload();
        if (isRunning())
            return;
        long periodMs = Math.max(1, 1000 / Math.max(1, eventsPerSecond));
        running = scenario.scheduleAtFixedRate(this::produceOne, 0, periodMs, TimeUnit.MILLISECONDS);
        log.info("Scenario started at about {} events per second.", eventsPerSecond);
    }

    public synchronized void stop() {
        if (running != null) {
            running.cancel(false);
            running = null;
        }
    }

    private void produceOne() {
        try {
            int cardId = 1 + random.nextInt(cards);
            int type = random.nextInt(10) < 7 ? TXN_WITHDRAWAL
                    : (random.nextInt(2) == 0 ? TXN_DEPOSIT : TXN_TRANSFER);
            pushCard(cardId, type, 20 + random.nextInt(2000));
        } catch (RuntimeException e) {
            log.warn("Scenario event dropped.", e);
        }
    }

    private void pushCard(int cardId, int type, long amount) {
        engine.pushEvent(CARD_STREAM, new SimpleEvent(
                new Object[]{cardId, type, Math.min(amount, MAX_SAFE_VALUE)},
                System.currentTimeMillis()));
        produced.incrementAndGet();
    }

    public void injectBigWithdrawal(int cardId) throws Exception {
        loadSampleWorkload();
        pushCard(cardId, TXN_WITHDRAWAL, 9_000);
    }

    public void injectBurst(int cardId) throws Exception {
        loadSampleWorkload();
        for (int i = 0; i < 6; i++)
            pushCard(cardId, TXN_WITHDRAWAL, 4_500);
    }

    public void injectPinStreak(int cardId) throws Exception {
        loadSampleWorkload();
        for (int i = 0; i < 3; i++)
            pushCard(cardId, TXN_PIN_FAILURE, 0);
        pushCard(cardId, TXN_WITHDRAWAL, 100); // the pattern emits once a following event arrives
    }

    public void awaitApplied() throws IOException {
        engine.awaitApplied();
    }


    public Map<String, Object> status() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("running", isRunning());
        status.put("sampleLoaded", sampleLoaded);
        status.put("cards", cards);
        status.put("produced", produced.get());
        status.put("alerts", alerts.get());
        status.put("lastSystemTime", engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence());
        status.put("directory", rootDir.toAbsolutePath().toString());
        status.put("streamCount", streams().size());
        status.put("subscriptionCount", jepcEngine.getQueries().size());
        status.put("storageBytes", sizeOf(rootDir));
        return status;
    }

    private static long sizeOf(Path path) {
        try {
            if (!Files.exists(path))
                return 0L;
            final long[] total = {0L};
            Files.walk(path).filter(Files::isRegularFile).forEach(p -> {
                try {
                    total[0] += Files.size(p);
                } catch (IOException ignored) {
                }
            });
            return total[0];
        } catch (IOException e) {
            return 0L;
        }
    }

    @Override
    public void close() {
        stop();
        scenario.shutdownNow();
    }
}
