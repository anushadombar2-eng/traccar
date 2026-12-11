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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.api.security.LoginResult;
import org.traccar.api.security.LoginService;
import org.traccar.broadcast.BroadcastService;
import org.traccar.model.ObjectOperation;
import org.traccar.model.RevokedToken;
import org.traccar.storage.Storage;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MultivaluedMap;

/**
 * Authentication of GPSWOX API calls: {@code user_api_hash} (query parameter or {@code user-api-hash} header) is a
 * Traccar access token. A one-time token ({@code ott} or {@code X-OTT}) is revoked after its first use.
 */
@Singleton
public class GpswoxAuthenticator {

    private static final Logger LOGGER = LoggerFactory.getLogger(GpswoxAuthenticator.class);

    private final LoginService loginService;
    private final Storage storage;
    private final BroadcastService broadcastService;

    @Inject
    public GpswoxAuthenticator(LoginService loginService, Storage storage, BroadcastService broadcastService) {
        this.loginService = loginService;
        this.storage = storage;
        this.broadcastService = broadcastService;
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    public static boolean isGpswoxPath(ContainerRequestContext requestContext) {
        String path = requestContext.getUriInfo().getPath(false);
        if (path.startsWith("/")) {
            path = path.substring(1);
        }
        return path.equals("gpswox") || path.startsWith("gpswox/");
    }

    public LoginResult authenticate(ContainerRequestContext requestContext) {
        MultivaluedMap<String, String> query = requestContext.getUriInfo().getQueryParameters();
        String hash = first(query.getFirst("user_api_hash"), requestContext.getHeaderString("user-api-hash"));
        String ott = first(query.getFirst("ott"), requestContext.getHeaderString("X-OTT"));
        try {
            if (hash != null) {
                LoginResult result = loginService.login(hash);
                return result != null && result.getUser() != null ? result : null;
            }
            if (ott != null) {
                LoginResult result = loginService.login(ott);
                if (result != null && result.getUser() != null && result.getTokenId() != null) {
                    revoke(result.getTokenId());
                    return result;
                }
            }
        } catch (Exception e) {
            LOGGER.debug("GPSWOX API authentication failed", e);
        }
        return null;
    }

    public void revoke(long tokenId) throws Exception {
        RevokedToken revokedToken = new RevokedToken();
        revokedToken.setId(tokenId);
        try {
            storage.addObject(revokedToken, new Request(new Columns.Include("id")));
        } catch (StorageException e) {
            LOGGER.debug("Token already revoked", e);
        }
        broadcastService.invalidateObject(true, RevokedToken.class, tokenId, ObjectOperation.ADD);
    }

}
