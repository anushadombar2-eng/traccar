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
package org.traccar.api.gpswox;

import org.traccar.api.security.FeaturePermissions;
import org.traccar.api.signature.TokenManager;
import org.traccar.api.signature.TokenPurpose;
import org.traccar.config.Keys;
import org.traccar.helper.DateUtil;
import org.traccar.mail.MailManager;
import org.traccar.model.Device;
import org.traccar.model.ObjectOperation;
import org.traccar.model.Permission;
import org.traccar.model.User;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sharing links for several objects. Each sharing is a temporary read-only user that sees the shared objects; the
 * link carries an access token of that user.
 */
@Singleton
public class SharingApi extends GpswoxModule {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Inject
    private TokenManager tokenManager;

    @Inject
    private MailManager mailManager;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "sharing", requires(FeaturePermissions.SHARING, FeaturePermissions.VIEW, this::list));
        router.add("POST", "sharing",
                requires(FeaturePermissions.SHARING, FeaturePermissions.EDIT, request -> save(request, null)));
        router.add("GET", "sharing/{id}", requires(FeaturePermissions.SHARING, FeaturePermissions.VIEW,
                request -> map("data", item(request, requestShare(request)))));
        router.add("PUT,POST", "sharing/{id}", requires(FeaturePermissions.SHARING, FeaturePermissions.EDIT,
                request -> save(request, requestShare(request))));
        router.add("DELETE", "sharing/{id}",
                requires(FeaturePermissions.SHARING, FeaturePermissions.REMOVE, this::delete));
        router.add("PUT,POST", "sharing/{id}/devices",
                requires(FeaturePermissions.SHARING, FeaturePermissions.EDIT, this::updateDevices));
    }

    private static String prefix(long userId) {
        return "share:" + userId + ":";
    }

    private List<User> shares(GpswoxRequest request) throws StorageException {
        List<User> result = new ArrayList<>();
        String prefix = prefix(request.getUserId());
        for (User user : storage.getObjects(User.class, new Request(
                new Columns.All(), new Condition.Contains(List.of("email"), prefix), new Order("id")))) {
            if (user.getTemporary() && user.getEmail().startsWith(prefix)) {
                result.add(user);
            }
        }
        return result;
    }

    private User requestShare(GpswoxRequest request) throws StorageException {
        long id = request.getPathId("id");
        User share = getObject(User.class, id);
        if (share == null || !share.getTemporary() || !share.getEmail().startsWith(prefix(request.getUserId()))) {
            throw GpswoxException.notFound("Sharing not found");
        }
        return share;
    }

    private Map<String, Object> item(GpswoxRequest request, User share) throws StorageException {
        GpswoxFormat format = format(request);
        String hash = share.getString("shareHash");
        String webUrl = request.getApiUrl().replaceAll("api/$", "");
        Map<String, Object> item = map(
                "id", share.getId(),
                "user_id", request.getUserId(),
                "name", share.getName(),
                "hash", hash,
                "link", hash != null ? webUrl + "?token=" + hash : null,
                "expiration_date", share.getExpirationTime() != null
                        && share.getExpirationTime().before(GpswoxParams.MAX_STORED_DATE)
                        ? format.dateTime(share.getExpirationTime()) : null,
                "active", share.getDisabled() ? 0 : 1,
                "delete_after_expiration", share.getBoolean("deleteAfterExpiration") ? 1 : 0);
        if (request.getParams().getStrings("includes").contains("devices")
                || "devices".equals(request.getParams().getString("includes"))) {
            item.put("devices", linkedIds(User.class, share.getId(), Device.class));
        }
        return item;
    }

    private Object list(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (User share : shares(request)) {
            items.add(item(request, share));
        }
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 15)));
        int page = Math.max(1, params.getInteger("page", 1));
        return map("data", page(items, perPage, page), "pagination",
                pagination(items.size(), perPage, page, "/api/sharing"));
    }

    private void syncDevices(GpswoxRequest request, User share, List<Long> deviceIds) throws Exception {
        Set<Long> wanted = new HashSet<>();
        for (long id : deviceIds) {
            requireObject(request, Device.class, id, "devices");
            wanted.add(id);
        }
        Set<Long> current = new HashSet<>(linkedIds(User.class, share.getId(), Device.class));
        for (long id : wanted) {
            if (!current.contains(id)) {
                storage.addPermission(new Permission(User.class, share.getId(), Device.class, id));
                broadcastService.invalidatePermission(true, User.class, share.getId(), Device.class, id, true);
            }
        }
        for (long id : current) {
            if (!wanted.contains(id)) {
                storage.removePermission(new Permission(User.class, share.getId(), Device.class, id));
                broadcastService.invalidatePermission(true, User.class, share.getId(), Device.class, id, false);
            }
        }
    }

    private Object save(GpswoxRequest request, User existing) throws Exception {
        if (permissionsService().getServer().getBoolean(Keys.DEVICE_SHARE_DISABLE.getKey())) {
            throw GpswoxException.forbidden("Sharing is disabled");
        }
        User owner = user(request);
        if (owner.getTemporary()) {
            throw GpswoxException.forbidden("Temporary users can not share objects");
        }
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        User share = existing != null ? existing : new User();
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            share.setName(name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        if (params.contains("active")) {
            share.setDisabled(!params.getBoolean("active", true));
        }
        boolean limited = params.getBoolean("enable_expiration_date", params.has("expiration_date"));
        Date expiration = existing != null ? existing.getExpirationTime() : null;
        if (params.contains("enable_expiration_date") || params.contains("expiration_date") || existing == null) {
            expiration = limited ? params.getStoredDate("expiration_date", format.getZone()) : null;
            if (limited && expiration == null) {
                throw GpswoxException.required("expiration_date");
            }
            if (expiration == null) {
                // a sharing without expiration lasts until the latest date that every database can store
                expiration = GpswoxParams.MAX_STORED_DATE;
            }
            expiration = DateUtil.min(expiration, owner.getExpirationTime());
        }
        share.setExpirationTime(expiration);
        if (params.contains("delete_after_expiration")) {
            share.getAttributes().put("deleteAfterExpiration", params.getBoolean("delete_after_expiration", false));
        }
        if (existing == null) {
            byte[] random = new byte[8];
            RANDOM.nextBytes(random);
            share.setEmail(prefix(request.getUserId()) + HexFormat.of().formatHex(random));
            share.setTemporary(true);
            share.setReadonly(true);
            share.setLimitCommands(true);
            share.setDisableReports(owner.getDisableReports()
                    || !config.getBoolean(Keys.WEB_SHARE_DEVICE_REPORTS));
            share.getAttributes().put("shareOwnerId", request.getUserId());
            share.setId(storage.addObject(share, new Request(new Columns.Exclude("id"))));
            share.getAttributes().put("shareHash",
                    tokenManager.generateToken(share.getId(), expiration, TokenPurpose.ACCESS));
            storage.updateObject(share, new Request(
                    new Columns.Include("attributes"), new Condition.Equals("id", share.getId())));
            actionLogger.create(request.getServletRequest(), request.getUserId(), share);
        } else {
            share.getAttributes().put("shareHash",
                    tokenManager.generateToken(share.getId(), expiration, TokenPurpose.ACCESS));
            storage.updateObject(share, new Request(
                    new Columns.Exclude("id"), new Condition.Equals("id", share.getId())));
            cacheManager.invalidateObject(true, User.class, share.getId(), ObjectOperation.UPDATE);
            actionLogger.edit(request.getServletRequest(), request.getUserId(), share);
        }
        if (params.contains("devices")) {
            syncDevices(request, share, params.getIds("devices"));
        }
        Map<String, Object> item = item(request, share);
        String email = params.getString("email");
        if (existing == null && email != null && email.matches("[^@\\s]+@[^@\\s]+") && mailManager.getEmailEnabled()) {
            User recipient = new User();
            recipient.setEmail(email);
            mailManager.sendMessage(recipient, false, "Shared objects: " + share.getName(),
                    "Open the shared objects: <a href=\"" + item.get("link") + "\">" + item.get("link") + "</a>");
        }
        return map("status", 1, "data", item);
    }

    private Object updateDevices(GpswoxRequest request) throws Exception {
        User share = requestShare(request);
        syncDevices(request, share, request.getParams().getIds("devices"));
        return map("status", 1, "data", item(request, share));
    }

    private Object delete(GpswoxRequest request) throws Exception {
        User share = requestShare(request);
        storage.removeObject(User.class, new Request(new Condition.Equals("id", share.getId())));
        cacheManager.invalidateObject(true, User.class, share.getId(), ObjectOperation.DELETE);
        actionLogger.remove(request.getServletRequest(), request.getUserId(), User.class, share.getId());
        return ok();
    }

}
