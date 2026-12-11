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
package org.traccar.forward;

import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.socket.DatagramPacket;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioDatagramChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import io.netty.util.ReferenceCountUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.EventLoopGroupFactory;
import org.traccar.config.Config;
import org.traccar.config.Keys;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Forwards raw device data to the destinations configured in the 'forwardServers' device attribute.
 */
@Singleton
public class DeviceForwarder {

    private static final Logger LOGGER = LoggerFactory.getLogger(DeviceForwarder.class);

    private static final int MAX_DESTINATIONS = 5;
    private static final long RESOLVE_CACHE_TIME = TimeUnit.MINUTES.toMillis(5);
    private static final int MAX_CACHE_SIZE = 1000;
    private static final int IDLE_TIMEOUT = 600;

    private final Bootstrap tcpBootstrap;
    private final Bootstrap udpBootstrap;
    private ChannelFuture udpFuture;

    private final Map<String, ChannelFuture> tcpConnections = new ConcurrentHashMap<>();
    private final Map<String, ResolvedDestinations> resolveCache = new ConcurrentHashMap<>();

    private record ResolvedDestinations(List<InetSocketAddress> addresses, long time) {
    }

    private static final class DiscardHandler extends ChannelInboundHandlerAdapter {

        @Override
        public void channelRead(ChannelHandlerContext context, Object msg) {
            ReferenceCountUtil.release(msg);
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext context, Object event) {
            if (event instanceof IdleStateEvent) {
                context.close();
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
            context.close();
        }

    }

    @Inject
    public DeviceForwarder(Config config, EventLoopGroupFactory eventLoopGroupFactory) {
        int connectTimeout = config.getInteger(Keys.SERVER_FORWARD_CONNECT_TIMEOUT);
        int writeTimeout = config.getInteger(Keys.SERVER_FORWARD_WRITE_TIMEOUT);

        tcpBootstrap = new Bootstrap()
                .group(eventLoopGroupFactory.getWorkerGroup())
                .channel(NioSocketChannel.class)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeout)
                .handler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel channel) {
                        channel.pipeline().addLast(new IdleStateHandler(0, 0, IDLE_TIMEOUT));
                        channel.pipeline().addLast(new WriteTimeoutHandler(writeTimeout, TimeUnit.MILLISECONDS));
                        channel.pipeline().addLast(new DiscardHandler());
                    }
                });

        udpBootstrap = new Bootstrap()
                .group(eventLoopGroupFactory.getWorkerGroup())
                .channel(NioDatagramChannel.class)
                .handler(new DiscardHandler());
    }

    /**
     * Parse a list of host:port values separated by semicolons, commas or spaces.
     */
    public static List<String[]> parseDestinations(String value) {
        List<String[]> result = new ArrayList<>();
        if (value == null) {
            return result;
        }
        for (String item : value.split("[;,\\s]+")) {
            if (result.size() >= MAX_DESTINATIONS) {
                break;
            }
            String host;
            String port;
            if (item.startsWith("[") && item.contains("]:")) {
                host = item.substring(1, item.indexOf("]:"));
                port = item.substring(item.indexOf("]:") + 2);
            } else if (item.indexOf(':') > 0 && item.indexOf(':') == item.lastIndexOf(':')) {
                host = item.substring(0, item.indexOf(':'));
                port = item.substring(item.indexOf(':') + 1);
            } else {
                continue;
            }
            if (!host.isEmpty() && port.matches("\\d{1,5}")
                    && Integer.parseInt(port) > 0 && Integer.parseInt(port) <= 65535) {
                result.add(new String[] {host, port});
            }
        }
        return result;
    }

    private static boolean isAllowed(InetAddress address) {
        return !address.isLoopbackAddress() && !address.isAnyLocalAddress()
                && !address.isLinkLocalAddress() && !address.isMulticastAddress();
    }

    public List<InetSocketAddress> resolve(String value) {
        long now = System.currentTimeMillis();
        ResolvedDestinations cached = resolveCache.get(value);
        if (cached != null && now - cached.time() < RESOLVE_CACHE_TIME) {
            return cached.addresses();
        }
        List<InetSocketAddress> addresses = new ArrayList<>();
        for (String[] destination : parseDestinations(value)) {
            InetSocketAddress address = new InetSocketAddress(destination[0], Integer.parseInt(destination[1]));
            if (address.isUnresolved()) {
                LOGGER.warn("Device forwarding host not resolved - {}", destination[0]);
            } else if (!isAllowed(address.getAddress())) {
                LOGGER.warn("Device forwarding destination not allowed - {}", address);
            } else {
                addresses.add(address);
            }
        }
        if (resolveCache.size() >= MAX_CACHE_SIZE) {
            resolveCache.clear();
        }
        resolveCache.put(value, new ResolvedDestinations(List.copyOf(addresses), now));
        return addresses;
    }

    /**
     * Forward data for a device connection.
     *
     * @param source device remote address, used to keep one destination connection per device connection
     * @param handshake initial messages of the connection, sent first on every new destination connection
     * @param data current message, or null if only the handshake should be sent
     */
    public void forward(
            SocketAddress source, Collection<InetSocketAddress> destinations, boolean datagram,
            List<byte[]> handshake, byte[] data) {
        for (InetSocketAddress destination : destinations) {
            if (datagram) {
                if (data != null) {
                    sendDatagram(destination, data);
                } else if (handshake != null) {
                    handshake.forEach(message -> sendDatagram(destination, message));
                }
            } else {
                sendStream(source, destination, handshake, data);
            }
        }
    }

    private void sendStream(SocketAddress source, InetSocketAddress destination, List<byte[]> handshake, byte[] data) {
        String key = source + ">" + destination;
        boolean created = false;
        ChannelFuture connectFuture = tcpConnections.get(key);
        if (connectFuture == null) {
            ChannelFuture future = tcpBootstrap.connect(destination);
            ChannelFuture existing = tcpConnections.putIfAbsent(key, future);
            if (existing != null) {
                future.channel().close();
                connectFuture = existing;
            } else {
                connectFuture = future;
                created = true;
                future.channel().closeFuture().addListener(closed -> tcpConnections.remove(key, future));
            }
        }
        List<byte[]> messages = new ArrayList<>();
        if (created && handshake != null) {
            messages.addAll(handshake);
        }
        if (data != null) {
            messages.add(data);
        }
        if (messages.isEmpty()) {
            return;
        }
        connectFuture.addListener((ChannelFutureListener) future -> {
            if (future.isSuccess()) {
                Channel channel = future.channel();
                for (byte[] message : messages) {
                    channel.write(Unpooled.wrappedBuffer(message));
                }
                channel.flush();
            } else {
                LOGGER.warn("Device forwarding connection error - {} - {}", destination,
                        future.cause() != null ? future.cause().getMessage() : "unknown");
            }
        });
    }

    private synchronized ChannelFuture getUdpChannel() {
        if (udpFuture == null || udpFuture.isDone() && !udpFuture.isSuccess()) {
            udpFuture = udpBootstrap.bind(0);
        }
        return udpFuture;
    }

    private void sendDatagram(InetSocketAddress destination, byte[] data) {
        getUdpChannel().addListener((ChannelFutureListener) future -> {
            if (future.isSuccess()) {
                future.channel().writeAndFlush(new DatagramPacket(Unpooled.wrappedBuffer(data), destination));
            }
        });
    }

    public void disconnect(SocketAddress source) {
        String prefix = source + ">";
        tcpConnections.forEach((key, future) -> {
            if (key.startsWith(prefix) && tcpConnections.remove(key, future)) {
                // close after queued messages are written, short connections may still be connecting
                future.addListener((ChannelFutureListener) connected -> {
                    if (connected.isSuccess()) {
                        connected.channel().writeAndFlush(Unpooled.EMPTY_BUFFER)
                                .addListener(ChannelFutureListener.CLOSE);
                    }
                });
            }
        });
    }

}
