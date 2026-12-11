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

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.util.Set;

/**
 * Serves the GPSWOX paths, for example {@code /api/get_devices}, from {@link GpswoxResource}. Paths that also
 * exist in the Traccar API ({@code devices} and {@code reports}) are only mapped when the request carries GPSWOX
 * credentials ({@code user_api_hash} or a one-time token).
 */
@PreMatching
public class GpswoxRoutingFilter implements ContainerRequestFilter {

    private static final Set<String> SHARED_PATHS = Set.of("devices", "reports");

    @Inject
    private GpswoxRouter router;

    public static boolean hasCredentials(ContainerRequestContext requestContext) {
        MultivaluedMap<String, String> query = requestContext.getUriInfo().getQueryParameters();
        return query.containsKey("user_api_hash") || query.containsKey("ott")
                || requestContext.getHeaderString("user-api-hash") != null
                || requestContext.getHeaderString("X-OTT") != null;
    }

    @Override
    public void filter(ContainerRequestContext requestContext) {
        UriInfo uriInfo = requestContext.getUriInfo();
        String path = uriInfo.getPath(false);
        if (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (path.equals("gpswox") || path.startsWith("gpswox/")) {
            return;
        }
        String first = path.split("/", 2)[0];
        if (!router.handles(first) || SHARED_PATHS.contains(first) && !hasCredentials(requestContext)) {
            return;
        }
        URI base = uriInfo.getBaseUri();
        String query = uriInfo.getRequestUri().getRawQuery();
        requestContext.setRequestUri(base, URI.create(base + "gpswox/" + path + (query != null ? "?" + query : "")));
    }

}
