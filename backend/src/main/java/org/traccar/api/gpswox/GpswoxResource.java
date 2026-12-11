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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.api.BaseResource;
import org.traccar.storage.StorageException;

import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;

/**
 * Entry point of the GPSWOX compatible API. Requests reach it under {@code /api/gpswox/...}; the
 * {@link GpswoxRoutingFilter} maps the original paths such as {@code /api/get_devices} here.
 */
@Path("gpswox")
public class GpswoxResource extends BaseResource {

    private static final Logger LOGGER = LoggerFactory.getLogger(GpswoxResource.class);

    private static final int MAX_BODY = 16 * 1024 * 1024;

    @Inject
    private GpswoxRouter router;

    @Inject
    private ObjectMapper objectMapper;

    @Context
    private HttpServletRequest request;

    @Context
    private UriInfo uriInfo;

    @Context
    private HttpHeaders headers;

    @Context
    private ContainerRequestContext requestContext;

    @PermitAll
    @GET
    @Path("{path: .*}")
    public Response get(@PathParam("path") String path) {
        return dispatch("GET", path);
    }

    @PermitAll
    @POST
    @Path("{path: .*}")
    public Response post(@PathParam("path") String path) {
        return dispatch("POST", path);
    }

    @PermitAll
    @PUT
    @Path("{path: .*}")
    public Response put(@PathParam("path") String path) {
        return dispatch("PUT", path);
    }

    @PermitAll
    @PATCH
    @Path("{path: .*}")
    public Response patch(@PathParam("path") String path) {
        return dispatch("PATCH", path);
    }

    @PermitAll
    @DELETE
    @Path("{path: .*}")
    public Response delete(@PathParam("path") String path) {
        return dispatch("DELETE", path);
    }

    private byte[] readBody(String method) throws IOException {
        if (method.equals("GET") && request.getContentLengthLong() <= 0) {
            return null;
        }
        // Jersey can read the first byte of a form body to check that the body is not empty, and keeps that byte
        // in its entity stream, so the servlet input stream would miss it
        try (InputStream input = requestContext.getEntityStream()) {
            return input != null ? input.readNBytes(MAX_BODY) : null;
        }
    }

    private Response dispatch(String method, String path) {
        try {
            GpswoxRouter.Match match = router.match(method, path);
            if (match == null) {
                throw router.exists(path)
                        ? new GpswoxException(405, "Method not allowed") : GpswoxException.notFound("Not found");
            }
            if (!match.route().open() && getUserId() == 0) {
                throw new GpswoxException(401, "Unauthenticated.");
            }
            String contentType = headers.getHeaderString(HttpHeaders.CONTENT_TYPE);
            byte[] body = readBody(method);
            boolean form = contentType != null
                    && contentType.toLowerCase(Locale.ROOT).startsWith(MediaType.APPLICATION_FORM_URLENCODED);
            Map<String, String[]> servletParameters = form && (body == null || body.length == 0)
                    ? request.getParameterMap() : null;
            GpswoxParams params = GpswoxParams.parse(
                    uriInfo.getQueryParameters(), servletParameters, contentType, body, objectMapper);
            GpswoxRequest gpswoxRequest = new GpswoxRequest(
                    getUserId(), method, path, match.params(), params, request, uriInfo.getBaseUri().toString());
            Object result = match.route().handler().handle(gpswoxRequest);
            if (result instanceof Response response) {
                return response;
            }
            return json(200, result);
        } catch (GpswoxException e) {
            return json(e.getStatus(), e.getBody());
        } catch (SecurityException e) {
            return error(403, e.getMessage() != null ? e.getMessage() : "Forbidden");
        } catch (IllegalArgumentException e) {
            return error(422, e.getMessage() != null ? e.getMessage() : "Invalid request");
        } catch (WebApplicationException e) {
            int status = e.getResponse().getStatus();
            return error(status, e.getMessage() != null ? e.getMessage() : "Request failed");
        } catch (StorageException e) {
            LOGGER.warn("GPSWOX API storage error", e);
            return error(500, "Storage error");
        } catch (Exception e) {
            LOGGER.warn("GPSWOX API error", e);
            return error(500, e.getMessage() != null ? e.getMessage() : "Server error");
        }
    }

    private Response error(int status, String message) {
        return json(status, new GpswoxException(status, message).getBody());
    }

    private Response json(int status, Object entity) {
        try {
            return Response.status(status)
                    .entity(objectMapper.writeValueAsString(entity))
                    .type(MediaType.APPLICATION_JSON_TYPE.withCharset("UTF-8"))
                    .build();
        } catch (JsonProcessingException e) {
            LOGGER.warn("GPSWOX API serialization error", e);
            return Response.serverError().build();
        }
    }

}
