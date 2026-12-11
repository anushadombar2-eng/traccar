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

import io.netty.buffer.ByteBuf;
import org.traccar.BaseProtocol;
import org.traccar.ServerManager;
import org.traccar.database.CommandsManager;
import org.traccar.media.VideoStreamManager;
import org.traccar.model.Command;
import org.traccar.model.Device;
import org.traccar.model.Position;
import org.traccar.model.ProtocolSettings;
import org.traccar.model.UserRestrictions;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Dash cameras (live video of JT808 / JT1078 devices and photo requests), the position insert endpoint and the
 * features that have no counterpart on this server.
 */
@Singleton
public class OtherApi extends GpswoxModule {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Inject
    private ServerManager serverManager;

    @Inject
    private CommandsManager commandsManager;

    @Inject
    private VideoStreamManager videoStreamManager;

    @Inject
    private Client client;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "devices/{id}/dash_cam", this::dashCam);
        router.add("POST", "devices/{id}/dash_cam/stream", this::startStream);
        router.add("DELETE", "devices/{id}/dash_cam/stream", this::stopStream);
        router.add("GET", "devices/{id}/dash_cam/stream/{token}", this::streamProxy);
        router.add("POST", "devices/{id}/dash_cam/photo/capture", this::capturePhoto);
        router.add("GET", "devices/{id}/dash_cam/media/status", request -> {
            requireDashCam(request);
            return ok("requests", List.of());
        });
        for (String[] route : new String[][] {
            {"POST", "devices/{id}/dash_cam/config"}, {"GET", "devices/{id}/dash_cam/filelist"},
            {"POST", "devices/{id}/dash_cam/filelist"}, {"POST", "devices/{id}/dash_cam/intercom"},
            {"DELETE", "devices/{id}/dash_cam/intercom"}, {"POST", "devices/{id}/dash_cam/replay"},
            {"DELETE", "devices/{id}/dash_cam/replay"}, {"POST", "devices/{id}/dash_cam/video/capture"},
            {"POST", "devices/{id}/dash_cam/video/request"}}) {
            router.add(route[0], route[1], request -> {
                requireDashCam(request);
                throw GpswoxException.unsupported("This dash cam feature");
            });
        }

        for (String[] route : new String[][] {
            {"GET", "user/secondary_credentials"}, {"POST", "user/secondary_credentials"},
            {"PUT", "user/secondary_credentials/{id}"}, {"DELETE", "user/secondary_credentials/{id}"},
            {"GET", "admin/client/{user_id}/secondary_credentials"},
            {"POST", "admin/client/{user_id}/secondary_credentials"},
            {"PUT", "admin/client/{user_id}/secondary_credentials/{id}"},
            {"DELETE", "admin/client/{user_id}/secondary_credentials/{id}"}}) {
            router.add(route[0], route[1], request -> {
                throw GpswoxException.unsupported("Secondary credentials");
            });
        }

        router.open("GET,POST", "insert.php", this::insert);
    }

    // Dash cam

    private BaseProtocol protocol(Device device) throws StorageException {
        Position position = latestPosition(device);
        return position != null ? serverManager.getProtocol(position.getProtocol()) : null;
    }

    private Device requireDashCam(GpswoxRequest request) throws StorageException {
        Device device = requireObject(request, Device.class, request.getPathId("id"), "id");
        BaseProtocol protocol = protocol(device);
        if (protocol == null || !protocol.getSupportedDataCommands().contains(Command.TYPE_VIDEO_START)) {
            throw GpswoxException.notFound("Dash cam is not available for this device.");
        }
        return device;
    }

    private static int channels(Device device) {
        return Math.max(1, Math.min(16, device.getInteger("cameraChannels", 1)));
    }

    private Object dashCam(GpswoxRequest request) throws Exception {
        Device device = requireDashCam(request);
        BaseProtocol protocol = protocol(device);
        List<Map<String, Object>> cameras = new ArrayList<>();
        for (int channel = 1; channel <= channels(device); channel++) {
            cameras.add(map("id", channel, "name", "Channel " + channel, "internal_id", channel));
        }
        boolean photo = protocol.getSupportedDataCommands().contains(Command.TYPE_REQUEST_PHOTO);
        return ok("data", map(
                "id", device.getId(),
                "name", device.getString("dashcamModel", protocol.getName()),
                "protocol", protocol.getName(),
                "time_range_replay", false,
                "replay", map("sources", List.of()),
                "cameras", cameras,
                "features", List.of(
                        map("id", 1, "name", "liveStreaming", "enabled", true, "options", List.of()),
                        map("id", 3, "name", "capturePhoto", "enabled", photo, "options", List.of()))));
    }

    private int camera(GpswoxRequest request, Device device) {
        int channel = request.getParams().getInteger("camera_id", 1);
        if (channel < 1 || channel > channels(device)) {
            throw GpswoxException.validation("camera_id", "The selected camera id is invalid.");
        }
        return channel;
    }

    private void sendCommand(GpswoxRequest request, Device device, String type, int channel) throws Exception {
        permissionsService().checkRestriction(request.getUserId(), UserRestrictions::getLimitCommands);
        Command command = new Command();
        command.setDeviceId(device.getId());
        command.setType(type);
        command.getAttributes().put(Command.KEY_INDEX, channel);
        command.getAttributes().put(Command.KEY_NO_QUEUE, true);
        commandsManager.sendCommand(command);
        actionLogger.command(request.getServletRequest(), request.getUserId(), 0, device.getId(), type);
    }

    private static String hash(GpswoxRequest request) {
        String value = request.getParams().getString("user_api_hash");
        if (value == null || value.isEmpty()) {
            value = request.getServletRequest().getHeader("user-api-hash");
        }
        return value != null ? value : "";
    }

    private static String streamUrl(GpswoxRequest request, Device device, int channel, String path) {
        return request.getApiUrl() + "devices/" + device.getId() + "/dash_cam/stream/" + channel
                + "?path=" + path + "&user_api_hash=" + URLEncoder.encode(hash(request), StandardCharsets.UTF_8);
    }

    private Object startStream(GpswoxRequest request) throws Exception {
        Device device = requireDashCam(request);
        int channel = camera(request, device);
        sendCommand(request, device, Command.TYPE_VIDEO_START, channel);
        return ok("url", streamUrl(request, device, channel, "live.m3u8"));
    }

    private Object stopStream(GpswoxRequest request) throws Exception {
        Device device = requireDashCam(request);
        int channel = camera(request, device);
        sendCommand(request, device, Command.TYPE_VIDEO_STOP, channel);
        videoStreamManager.removeStream(device.getId(), channel);
        return ok("code", 200, "message", null, "response", "{}");
    }

    private Object streamProxy(GpswoxRequest request) throws Exception {
        Device device = requireDashCam(request);
        int channel;
        try {
            channel = Integer.parseInt(request.getPathParam("token"));
        } catch (NumberFormatException e) {
            throw GpswoxException.notFound("Stream not found");
        }
        String path = request.getParams().getString("path", "live.m3u8");
        if ("live.m3u8".equals(path)) {
            StringBuilder playlist = new StringBuilder();
            for (String line : videoStreamManager.getPlaylist(device.getId(), channel).split("\n")) {
                playlist.append(line.matches("\\d+\\.ts") ? streamUrl(request, device, channel, line) : line)
                        .append('\n');
            }
            return Response.ok(playlist.toString(), "application/vnd.apple.mpegurl").build();
        }
        if (!path.matches("\\d{1,9}\\.ts")) {
            throw GpswoxException.notFound("Segment not found");
        }
        ByteBuf data = videoStreamManager.getSegment(
                device.getId(), channel, Integer.parseInt(path.substring(0, path.length() - 3)));
        if (data == null) {
            throw GpswoxException.notFound("Segment not found");
        }
        byte[] bytes = new byte[data.readableBytes()];
        data.getBytes(data.readerIndex(), bytes);
        return Response.ok(bytes, "video/mp2t").build();
    }

    private Object capturePhoto(GpswoxRequest request) throws Exception {
        Device device = requireDashCam(request);
        if (!protocol(device).getSupportedDataCommands().contains(Command.TYPE_REQUEST_PHOTO)) {
            throw GpswoxException.unsupported("Photo capture");
        }
        sendCommand(request, device, Command.TYPE_REQUEST_PHOTO, camera(request, device));
        byte[] token = new byte[8];
        RANDOM.nextBytes(token);
        return ok("token", HexFormat.of().formatHex(token), "code", 200, "message", null);
    }

    // Position insert

    private Object insert(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String uniqueId = params.getString("uniqueId");
        if (uniqueId == null || uniqueId.isEmpty()) {
            throw GpswoxException.required("uniqueId");
        }
        Double latitude = params.getDouble("latitude");
        Double longitude = params.getDouble("longitude");
        if (latitude == null || longitude == null || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw GpswoxException.validation("latitude", "Valid latitude and longitude are required.");
        }
        ProtocolSettings osmand = storage.getObject(ProtocolSettings.class, new Request(
                new Columns.All(), new Condition.Equals("protocol", "osmand")));
        if (osmand == null || osmand.getTransport() == ProtocolSettings.Transport.DISABLED || osmand.getPort() <= 0) {
            throw GpswoxException.unsupported("Position insert");
        }
        WebTarget target = client.target("http://127.0.0.1:" + osmand.getPort() + "/")
                .queryParam("id", uniqueId)
                .queryParam("lat", latitude)
                .queryParam("lon", longitude)
                .queryParam("valid", "true");
        Long time = params.getLong("fixTime");
        String fixTime = params.getString("fixTime");
        if (fixTime != null && !fixTime.isEmpty()) {
            if (fixTime.matches("\\d{12,}")) {
                target = target.queryParam("timestamp", Long.parseLong(fixTime) / 1000);
            } else if (fixTime.matches("\\d{9,11}")) {
                target = target.queryParam("timestamp", time);
            } else {
                target = target.queryParam("timestamp", GpswoxParams.parseDate(fixTime, ZoneOffset.UTC)
                        .getTime() / 1000);
            }
        }
        for (String[] field : new String[][] {{"speed", "speed"}, {"course", "bearing"}, {"altitude", "altitude"}}) {
            Double value = params.getDouble(field[0]);
            if (value != null) {
                target = target.queryParam(field[1], value);
            }
        }
        GpswoxParams attributes = params.getMap("attributes");
        for (Map.Entry<String, Object> entry : attributes.getValues().entrySet()) {
            if (entry.getKey().matches("[A-Za-z][A-Za-z0-9_]{0,63}") && entry.getValue() != null
                    && !(entry.getValue() instanceof Map) && !(entry.getValue() instanceof List)) {
                target = target.queryParam(entry.getKey(), String.valueOf(entry.getValue()));
            }
        }
        try (Response response = target.request().get()) {
            if (response.getStatus() >= 300) {
                return map("status", 0, "message", "Position rejected");
            }
        }
        return ok();
    }

}
