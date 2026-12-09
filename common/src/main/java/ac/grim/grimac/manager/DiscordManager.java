package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.GrimUser;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.manager.init.ReloadableInitable;
import ac.grim.grimac.manager.init.start.StartableInitable;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import ac.grim.grimac.utils.common.arguments.CommonGrimArguments;
import ac.grim.grimac.utils.data.webhook.discord.CompiledDiscordTemplate;
import ac.grim.grimac.utils.data.webhook.discord.Embed;
import ac.grim.grimac.utils.data.webhook.discord.EmbedField;
import ac.grim.grimac.utils.data.webhook.discord.EmbedFooter;
import ac.grim.grimac.utils.data.webhook.discord.WebhookMessage;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.awt.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public class DiscordManager implements StartableInitable, ReloadableInitable {
    private static final Predicate<String> WEBHOOK_REGEX = Pattern.compile("^https://(?:canary\\.)?discord\\.com/api(?:/v\\d+)?/webhooks/\\d+/[\\w-]+(\\?thread_id=\\d+)?$").asMatchPredicate();
    private static final Predicate<String> HTTPS_URL_REGEX = Pattern.compile("^https://[^/@\\s:]+(?::\\d{1,5})?/\\S*$").asMatchPredicate();
    private static final Duration timeout = Duration.ofMillis(CommonGrimArguments.URL_TIMEOUT.value());
    private static final HttpClient client = HttpClient.newBuilder().connectTimeout(timeout).build();
    private static final int MAX_QUEUE_SIZE = 256;
    private static final int MAX_RETRIES = 2;
    private static final BlockingQueue<QueuedRequest> requests = new ArrayBlockingQueue<>(MAX_QUEUE_SIZE);
    private static final AtomicBoolean taskStarted = new AtomicBoolean();
    private static final AtomicBoolean sending = new AtomicBoolean();
    private static final AtomicLong lastQueueWarning = new AtomicLong();
    private static volatile long rateLimitedUntil;
    private URI url;
    private int embedColor;
    private CompiledDiscordTemplate compiledContent;
    private char backtickReplacement = '\u02CB';
    private String embedTitle = "";
    private boolean includeTimestamp;
    private boolean includeVerbose;
    private @Nullable String embedImageUrl;
    private @Nullable String embedThumbnailUrl;
    private @Nullable String embedFooterUrl;
    private String embedFooterText = "";

    private static final Pattern URL_PATTERN = Pattern.compile("^https?://(?:www\\.)?[-a-z0-9@:%._+~#=]{1,256}\\.[a-z0-9()]{1,6}\\b[-a-z0-9()@:%_+.~#?&/=]*$", Pattern.CASE_INSENSITIVE);

    private static final class QueuedRequest {
        private final HttpRequest request;
        private final CompletableFuture<Boolean> future;
        private int attempts;

        private QueuedRequest(HttpRequest request, CompletableFuture<Boolean> future) {
            this.request = request;
            this.future = future;
        }
    }

    private static String validatedConfigURL(String configPath, String defaultURL) {
        String url = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse(configPath, defaultURL);
        if (url == null || url.isBlank()) return defaultURL;
        if (URL_PATTERN.matcher(url).matches()) {
            return url;
        } else {
            LogUtil.warn("Invalid embed url for config path " + configPath);
            return defaultURL;
        }
    }

    @Override
    public void start() {
        reload();
    }

    @Override
    public void reload() {
        // Reset stale URL/queue state before reading the new configuration.
        url = null;
        QueuedRequest drained;
        while ((drained = requests.poll()) != null) {
            // A reload disables or changes the webhook; don't leave callers waiting on a future
            // whose request has just been removed from the queue.
            drained.future.complete(false);
        }
        rateLimitedUntil = 0;
        sending.set(false);

        try {
            // Yes all of these fields should technically be volatile so they will be updated correctly on reload for HTTP threads to read
            // No we're not going to pay for atomic reads in the hot loop however cheap for a one in a billion chance to read an outdated config
            // When your discord webhook settings are changed (who changes them in prod?) that can be fixed with a restart
            ConfigManager config = GrimAPI.INSTANCE.getConfigManager().getConfig();
            if (!config.getBooleanElse("enabled", false)) {
                return;
            }

            String webhook = config.getStringElse("webhook", "");
            boolean strictValidation = !config.getBooleanElse("disable-webhook-validation", false);

            if (webhook.isEmpty()) {
                url = null;
            } else if (strictValidation) {
                if (!WEBHOOK_REGEX.test(webhook)) {
                    LogUtil.error("Discord webhook URL does not match expected format"
                            + " (https://discord.com/api/webhooks/<id>/<token>)");
                    LogUtil.error("If you are using a proxy or custom endpoint,"
                            + " set 'disable-webhook-validation: true' in the Discord config.");
                    url = null;
                } else {
                    url = new URI(webhook);
                }
            } else {
                if (!HTTPS_URL_REGEX.test(webhook)) {
                    LogUtil.error("Discord webhook URL is not a valid HTTPS URL");
                    url = null;
                } else {
                    LogUtil.info("Webhook validation disabled — using custom endpoint: " + redactUrl(webhook));
                    url = new URI(webhook);
                }
            }
            // not adding these to the config since they may change in the future
            // mainly for just for allowing more customization
            embedImageUrl = validatedConfigURL("embed-image-url", null);
            embedThumbnailUrl = validatedConfigURL("embed-thumbnail-url", "https://crafthead.net/helm/%uuid%");
            embedFooterUrl = validatedConfigURL("embed-footer-url", "https://grim.ac/images/grim.png");
            embedFooterText = config.getStringElse("embed-footer-text", "v%grim_version%");
            embedTitle = config.getStringElse("embed-title", "**Grim Alert**");

            try {
                embedColor = Color.decode(config.getStringElse("embed-color", "#00FFFF")).getRGB();
            } catch (NumberFormatException e) {
                LogUtil.warn("Discord embed color is invalid");
            }

            StringBuilder sb = new StringBuilder();
            for (String string : config.getStringListElse("violation-content", getDefaultContents())) {
                sb.append(string).append("\n");
            }
            includeTimestamp = config.getBooleanElse("include-timestamp", true);
            includeVerbose = config.getBooleanElse("include-verbose", true);
            String btReplace = config.getStringElse("backtick-replacement-char", "\u02CB");
            backtickReplacement = (btReplace.isEmpty()) ? '\u02CB' : btReplace.charAt(0);
            compiledContent = CompiledDiscordTemplate.compile(sb.toString());
        } catch (Exception e) {
            url = null;
            // Do not log the exception message: URI parsing errors can echo the full webhook URL/token.
            LogUtil.error("Failed to load Discord webhook configuration (" + e.getClass().getSimpleName() + ")");
        }
    }

    @Contract(value = " -> new", pure = true)
    private @NotNull @Unmodifiable List<@NotNull String> getDefaultContents() {
        return List.of(
                "**Player**: `%player%`",
                "**Check**: %check%",
                "**Violations**: %violations%",
                "**Client Version**: %version%",
                "**Brand**: `%brand%`",
                "**Ping**: %ping%",
                "**TPS**: %tps%"
        );
    }

    public void sendAlert(@NotNull GrimPlayer player, String verbose, String checkName, int violations) {
        if (isDisabled()) {
            return;
        }

        try {
            // Per-alert overlay — avoids polluting the global static map
            Map<String, String> statics = new HashMap<>(GrimAPI.INSTANCE.getExternalAPI().getStaticReplacements());
            statics.put("%check%", checkName);
            statics.put("%violations%", Integer.toString(violations));

            Map<String, Function<GrimUser, String>> dynamics = GrimAPI.INSTANCE.getExternalAPI().getVariableReplacements();

            String content = truncate(compiledContent.render(player, statics, dynamics, backtickReplacement), WebhookMessage.MAX_CONTENT_LENGTH);

            Embed embed = new Embed(content)
                    .color(embedColor)
                    .title(truncate(embedTitle, Embed.MAX_TITLE_LENGTH))
                    .imageURL(renderPlaceholder(player, embedImageUrl))
                    .thumbnailURL(renderPlaceholder(player, embedThumbnailUrl))
                    .footer(new EmbedFooter(
                            truncate(renderPlaceholder(player, embedFooterText), EmbedFooter.MAX_TEXT_LENGTH),
                            renderPlaceholder(player, embedFooterUrl)
                    ));

            if (includeTimestamp) embed.timestamp(Instant.now());

            if (verbose != null && !verbose.isEmpty() && includeVerbose) {
                String safeVerbose = truncate(CompiledDiscordTemplate.escapeMarkdown(verbose), EmbedField.MAX_VALUE_LENGTH);
                embed.addFields(new EmbedField("Verbose", safeVerbose, true));
            }

            sendWebhookMessage(new WebhookMessage().addEmbeds(embed));
        } catch (Throwable t) {
            // Never let alert formatting/limits break anticheat flow.
            LogUtil.error("Failed to build Discord webhook alert", t);
        }
    }

    public CompletableFuture<Boolean> sendWebhookMessage(WebhookMessage message) {
        if (isDisabled()) return CompletableFuture.completedFuture(false);

        CompletableFuture<Boolean> future = new CompletableFuture<>();
        final HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(url)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(message.toJson().toString()))
                    .timeout(timeout)
                    .build();
        } catch (Throwable t) {
            // Do not log the exception message: it may contain the full webhook URL/token.
            LogUtil.error("Failed to build Discord webhook request (" + t.getClass().getSimpleName() + ")");
            future.complete(false);
            return future;
        }

        QueuedRequest queued = new QueuedRequest(request, future);
        if (!requests.offer(queued)) {
            // Bounded queue protects against memory exhaustion when Discord is down/rate-limited.
            future.complete(false);
            long now = System.currentTimeMillis();
            long last = lastQueueWarning.get();
            if (now - last > 5000 && lastQueueWarning.compareAndSet(last, now)) {
                LogUtil.warn("Dropped Discord webhook message because the queue is full (" + MAX_QUEUE_SIZE + ").");
            }
            return future;
        }

        if (!taskStarted.getAndSet(true)) {
            try {
                // there's probably a better way to handle rate limits, but this works, so whatever.
                GrimAPI.INSTANCE.getScheduler().getAsyncScheduler().runAtFixedRate(GrimAPI.INSTANCE.getGrimPlugin(), DiscordManager::tick, 0, 1);
            } catch (Throwable t) {
                requests.remove(queued);
                future.complete(false);
                taskStarted.set(false);
                LogUtil.error("Failed to start Discord webhook sender task", t);
            }
        }

        return future;
    }

    public boolean isDisabled() {
        return url == null;
    }

    private static void tick() {
        if (sending.get() || rateLimitedUntil > System.currentTimeMillis()) return;

        QueuedRequest queued = requests.peek();
        if (queued == null) return;
        if (!sending.compareAndSet(false, true)) return;

        try {
            client.sendAsync(queued.request, HttpResponse.BodyHandlers.discarding()).whenComplete((response, throwable) -> {
                try {
                    if (throwable != null) {
                        // HttpClient exceptions can include the request URI; only log the type.
                        LogUtil.error("Exception caught while sending a Discord webhook alert ("
                                + throwable.getClass().getSimpleName() + ")");
                        requests.remove(queued);
                        queued.future.complete(false);
                        return;
                    }

                    if (response == null) {
                        requests.remove(queued);
                        queued.future.complete(false);
                        return;
                    }

                    int status = response.statusCode();
                    if (status == 429) {
                        long resetSeconds = response.headers().firstValueAsLong("X-RateLimit-Reset")
                                .orElse((System.currentTimeMillis() + 5000L) / 1000L);
                        rateLimitedUntil = Math.max(resetSeconds * 1000L, rateLimitedUntil);
                        queued.attempts++;
                        if (queued.attempts > MAX_RETRIES) {
                            requests.remove(queued);
                            queued.future.complete(false);
                        }
                        return;
                    }

                    requests.remove(queued);
                    if (status >= 200 && status < 300) {
                        queued.future.complete(true);
                    } else {
                        LogUtil.error("Encountered status code " + status + " while sending a Discord webhook alert.");
                        queued.future.complete(false);
                    }
                } catch (Throwable t) {
                    requests.remove(queued);
                    queued.future.completeExceptionally(t);
                    LogUtil.error("Failed to process Discord webhook response ("
                            + t.getClass().getSimpleName() + ")");
                } finally {
                    sending.set(false);
                }
            });
        } catch (Throwable t) {
            requests.remove(queued);
            queued.future.complete(false);
            sending.set(false);
            LogUtil.error("Failed to send Discord webhook alert (" + t.getClass().getSimpleName() + ")");
        }
    }

    private static @Nullable String renderPlaceholder(@NotNull GrimPlayer player, @Nullable String template) {
        if (template == null) return null;
        return MessageUtil.replacePlaceholders(player, template, false);
    }

    private static @NotNull String truncate(@Nullable String value, int maxLength) {
        if (value == null) return "";
        if (maxLength <= 0 || value.length() <= maxLength) return value;
        if (maxLength <= 3) return value.substring(0, maxLength);
        return value.substring(0, maxLength - 3) + "...";
    }

    private static @NotNull String redactUrl(@NotNull String webhook) {
        try {
            URI uri = URI.create(webhook);
            String host = uri.getHost();
            return uri.getScheme() + "://" + (host == null ? "<unknown-host>" : host) + "/...";
        } catch (Exception ignored) {
            return "<invalid-url>";
        }
    }
}
