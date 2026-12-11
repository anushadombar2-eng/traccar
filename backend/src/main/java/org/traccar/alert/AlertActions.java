/*
 * Copyright 2026 Anton Tananaev (anton@traccar.org)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traccar.alert;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.api.signature.TokenManager;
import org.traccar.api.signature.TokenPurpose;
import org.traccar.config.Config;
import org.traccar.config.Keys;
import org.traccar.helper.DateUtil;
import org.traccar.mail.MailManager;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Notification;
import org.traccar.model.Permission;
import org.traccar.model.Position;
import org.traccar.model.User;
import org.traccar.notification.NotificationFormatter;
import org.traccar.notification.NotificationMessage;
import org.traccar.session.cache.CacheManager;
import org.traccar.storage.Storage;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Delivery options of alerts that run once per event, not once per user: webhook, emails to listed addresses and
 * emails with a temporary link to the object on the map.
 */
@Singleton
public class AlertActions {

    private static final Logger LOGGER = LoggerFactory.getLogger(AlertActions.class);

    private static final long SHARE_DURATION = TimeUnit.DAYS.toMillis(1);
    private static final String EMAIL_PATTERN = "[^@\\s]+@[^@\\s]+\\.[^@\\s]+";

    private final Config config;
    private final Client client;
    private final ObjectMapper objectMapper;
    private final MailManager mailManager;
    private final NotificationFormatter notificationFormatter;
    private final Storage storage;
    private final TokenManager tokenManager;
    private final CacheManager cacheManager;

    @Inject
    public AlertActions(
            Config config, Client client, ObjectMapper objectMapper, MailManager mailManager,
            NotificationFormatter notificationFormatter, Storage storage, TokenManager tokenManager,
            CacheManager cacheManager) {
        this.config = config;
        this.client = client;
        this.objectMapper = objectMapper;
        this.mailManager = mailManager;
        this.notificationFormatter = notificationFormatter;
        this.storage = storage;
        this.tokenManager = tokenManager;
        this.cacheManager = cacheManager;
    }

    public void run(Notification notification, User user, Event event, Position position) {
        String webhook = notification.getString("webhookUrl");
        if (webhook != null && !webhook.isBlank()) {
            sendWebhook(webhook.trim(), notification, event, position);
        }
        Set<String> emails = AlertRules.splitList(notification.getString("emails"));
        Set<String> shareEmails = AlertRules.splitList(notification.getString("shareEmails"));
        if (emails.isEmpty() && shareEmails.isEmpty()) {
            return;
        }
        if (!mailManager.getEmailEnabled()) {
            LOGGER.info("Alert emails skipped, mail server is not configured");
            return;
        }
        NotificationMessage message = notificationFormatter.formatMessage(notification, user, event, position);
        emails.forEach(email -> sendMail(email, message.subject(), message.body()));
        if (!shareEmails.isEmpty()) {
            String link = createShareLink(user, event.getDeviceId());
            if (link != null) {
                String html = "<br>Live location for 24 hours: <a href=\"" + link + "\">" + link + "</a><br>";
                String body = message.body().contains("</body>")
                        ? message.body().replace("</body>", html + "</body>") : message.body() + html;
                shareEmails.forEach(email -> sendMail(email, message.subject(), body));
            }
        }
    }

    private void sendMail(String email, String subject, String body) {
        if (!email.matches(EMAIL_PATTERN)) {
            LOGGER.warn("Alert email address ignored - {}", email);
            return;
        }
        User recipient = new User();
        recipient.setEmail(email);
        mailManager.sendMessage(recipient, false, subject, body).exceptionally(throwable -> {
            LOGGER.warn("Alert email failed", throwable);
            return null;
        });
    }

    private static boolean isPublic(InetAddress address) {
        return !address.isLoopbackAddress() && !address.isAnyLocalAddress() && !address.isLinkLocalAddress()
                && !address.isSiteLocalAddress() && !address.isMulticastAddress();
    }

    private void sendWebhook(String url, Notification notification, Event event, Position position) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            LOGGER.warn("Alert webhook URL is invalid - {}", url);
            return;
        }
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null) {
            LOGGER.warn("Alert webhook URL is not HTTP - {}", url);
            return;
        }
        Map<String, Object> alert = new LinkedHashMap<>();
        alert.put("id", notification.getId());
        alert.put("name", notification.getDescription());
        alert.put("type", notification.getType());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("alert", alert);
        data.put("event", event);
        data.put("position", position);
        data.put("device", cacheManager.getObject(Device.class, event.getDeviceId()));
        String json;
        try {
            json = objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            LOGGER.warn("Alert webhook data error", e);
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                    if (!isPublic(address)) {
                        LOGGER.warn("Alert webhook to a local address is not allowed - {}", uri.getHost());
                        return;
                    }
                }
                try (Response response = client.target(uri).request()
                        .post(Entity.entity(json, MediaType.APPLICATION_JSON))) {
                    if (response.getStatus() >= 400) {
                        LOGGER.warn("Alert webhook failed with status {} - {}", response.getStatus(), uri.getHost());
                    }
                }
            } catch (Exception e) {
                LOGGER.warn("Alert webhook failed - {}", uri.getHost(), e);
            }
        });
    }

    private String createShareLink(User user, long deviceId) {
        String webUrl = config.getString(Keys.WEB_URL);
        if (webUrl == null) {
            LOGGER.warn("Alert share link skipped, web.url is not configured");
            return null;
        }
        if (cacheManager.getServer().getBoolean(Keys.DEVICE_SHARE_DISABLE.getKey()) || user.getTemporary()) {
            return null;
        }
        try {
            Date expiration = new Date(System.currentTimeMillis() + SHARE_DURATION);
            String shareEmail = "user:" + user.getId() + ":device:" + deviceId;
            User share = storage.getObject(User.class, new Request(
                    new Columns.All(), new Condition.Equals("email", shareEmail)));
            if (share == null) {
                Device device = cacheManager.getObject(Device.class, deviceId);
                share = new User();
                share.setName(device != null ? device.getName() : shareEmail);
                share.setEmail(shareEmail);
                share.setExpirationTime(DateUtil.min(expiration, user.getExpirationTime()));
                share.setTemporary(true);
                share.setReadonly(true);
                share.setLimitCommands(true);
                share.setDisableReports(true);
                share.setId(storage.addObject(share, new Request(new Columns.Exclude("id"))));
                storage.addPermission(new Permission(User.class, share.getId(), Device.class, deviceId));
            } else if (!share.getTemporary()) {
                return null;
            }
            if (share.getExpirationTime() != null) {
                if (!share.getExpirationTime().after(new Date())) {
                    return null; // an existing share expired, it is not extended by alerts
                }
                expiration = DateUtil.min(expiration, share.getExpirationTime());
            }
            String token = tokenManager.generateToken(share.getId(), expiration, TokenPurpose.ACCESS);
            return webUrl.replaceAll("/+$", "") + "/?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Alert share link failed", e);
            return null;
        }
    }

}
