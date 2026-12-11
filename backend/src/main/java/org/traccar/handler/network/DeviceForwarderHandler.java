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
package org.traccar.handler.network;

import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.socket.DatagramChannel;
import io.netty.channel.socket.DatagramPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.config.Keys;
import org.traccar.forward.DeviceForwarder;
import org.traccar.helper.model.AttributeUtil;
import org.traccar.session.ConnectionManager;
import org.traccar.session.DeviceSession;
import org.traccar.session.cache.CacheManager;

import jakarta.inject.Inject;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Copies raw device data to the servers configured for the device. Messages received before the device is
 * identified are kept, so the destination also receives the login or identification messages.
 */
public class DeviceForwarderHandler extends ChannelInboundHandlerAdapter {

    private static final Logger LOGGER = LoggerFactory.getLogger(DeviceForwarderHandler.class);

    private static final int MAX_PENDING_MESSAGES = 16;
    private static final int MAX_PENDING_BYTES = 16 * 1024;

    private ConnectionManager connectionManager;
    private CacheManager cacheManager;
    private DeviceForwarder deviceForwarder;

    private List<byte[]> pending = new ArrayList<>();
    private int pendingBytes;
    private List<byte[]> handshake;

    @Inject
    public void setConnectionManager(ConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @Inject
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Inject
    public void setDeviceForwarder(DeviceForwarder deviceForwarder) {
        this.deviceForwarder = deviceForwarder;
    }

    private Long findDeviceId(Channel channel, SocketAddress remoteAddress) {
        DeviceSession deviceSession = connectionManager.findDeviceSession(channel, remoteAddress);
        return deviceSession != null ? deviceSession.getDeviceId() : null;
    }

    private String getServers(long deviceId) {
        try {
            String servers = AttributeUtil.lookup(cacheManager, Keys.DEVICE_FORWARD_SERVERS, deviceId);
            return servers != null && !servers.isBlank() ? servers : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        boolean datagram = ctx.channel() instanceof DatagramChannel;
        SocketAddress remoteAddress;
        ByteBuf buffer;
        if (datagram) {
            DatagramPacket packet = (DatagramPacket) msg;
            remoteAddress = packet.sender();
            buffer = packet.content();
        } else {
            remoteAddress = ctx.channel().remoteAddress();
            buffer = (ByteBuf) msg;
        }

        Long deviceId = null;
        byte[] data = null;
        try {
            deviceId = findDeviceId(ctx.channel(), remoteAddress);
            boolean collect;
            if (deviceId != null) {
                collect = getServers(deviceId) != null;
            } else {
                collect = datagram || handshake == null;
            }
            if (collect) {
                data = new byte[buffer.readableBytes()];
                buffer.getBytes(buffer.readerIndex(), data);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Device forwarding error", e);
        }

        super.channelRead(ctx, msg);

        if (data != null) {
            try {
                handleData(ctx.channel(), remoteAddress, datagram, deviceId, data);
            } catch (RuntimeException e) {
                LOGGER.warn("Device forwarding error", e);
            }
        }
    }

    private void handleData(Channel channel, SocketAddress remoteAddress, boolean datagram, Long knownId, byte[] data) {
        Long deviceId = knownId != null ? knownId : findDeviceId(channel, remoteAddress);
        if (datagram) {
            if (deviceId != null) {
                forward(deviceId, remoteAddress, null, data);
            }
        } else if (handshake == null) {
            if (deviceId != null) {
                List<byte[]> messages = pending != null ? pending : new ArrayList<>();
                messages.add(data);
                handshake = messages;
                pending = null;
                forward(deviceId, remoteAddress, handshake, null);
            } else if (pending != null) {
                pending.add(data);
                pendingBytes += data.length;
                if (pending.size() >= MAX_PENDING_MESSAGES || pendingBytes >= MAX_PENDING_BYTES) {
                    pending = null; // device is not identified yet, stop buffering
                }
            }
        } else if (deviceId != null) {
            forward(deviceId, remoteAddress, handshake, data);
        }
    }

    private void forward(long deviceId, SocketAddress remoteAddress, List<byte[]> initial, byte[] data) {
        String servers = getServers(deviceId);
        if (servers == null) {
            return;
        }
        List<InetSocketAddress> destinations = deviceForwarder.resolve(servers);
        if (destinations.isEmpty()) {
            return;
        }
        String protocol = AttributeUtil.lookup(cacheManager, Keys.DEVICE_FORWARD_PROTOCOL, deviceId);
        deviceForwarder.forward(remoteAddress, destinations, "udp".equalsIgnoreCase(protocol), initial, data);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        if (!(ctx.channel() instanceof DatagramChannel)) {
            deviceForwarder.disconnect(ctx.channel().remoteAddress());
            pending = null;
            handshake = null;
        }
        super.channelInactive(ctx);
    }

}
