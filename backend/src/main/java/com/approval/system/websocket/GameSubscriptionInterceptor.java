package com.approval.system.websocket;

import com.approval.system.service.IGobangService;
import com.approval.system.service.IGameService;
import com.approval.system.service.IMahjongService;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;

import java.security.Principal;
import java.util.Map;

/**
 * STOMP 入站拦截：
 * <ul>
 *   <li>CONNECT：把握手时放进 session 的 userId 绑定成连接的 Principal，
 *       这样服务端可以用 convertAndSendToUser 只发给这个用户（麻将手牌走这条路）；</li>
 *   <li>SUBSCRIBE：只允许参与者订阅房间主题或本人的麻将队列。</li>
 *   <li>SEND：只允许参与者向房间业务处理器发送指令，不允许向代理广播。</li>
 * </ul>
 */
public class GameSubscriptionInterceptor implements ChannelInterceptor {

    private final IGameService gameService;
    private final IGobangService gobangService;
    private final IMahjongService mahjongService;

    public GameSubscriptionInterceptor(IGameService gameService, IGobangService gobangService, IMahjongService mahjongService) {
        this.gameService = gameService;
        this.gobangService = gobangService;
        this.mahjongService = mahjongService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }
        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            bindUser(accessor);
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            validateDestination(accessor, false);
        } else if (StompCommand.SEND.equals(accessor.getCommand())) {
            validateDestination(accessor, true);
        }
        return message;
    }

    private void bindUser(StompHeaderAccessor accessor) {
        Long userId = getUserId(accessor.getSessionAttributes());
        if (accessor.getUser() == null && userId != null) {
            accessor.setUser(new StompUserPrincipal(userId));
        }
    }

    private void validateDestination(StompHeaderAccessor accessor, boolean sending) {
        String dest = accessor.getDestination();
        Long userId = getUserId(accessor.getSessionAttributes());
        String[] parts = dest == null ? new String[0] : dest.split("/", -1);
        boolean topic = !sending && parts.length == 4 && "topic".equals(parts[1]);
        boolean queue = !sending && parts.length == 5 && "user".equals(parts[1])
                && "queue".equals(parts[2]) && "mahjong".equals(parts[3]);
        boolean app = sending && parts.length >= 5 && "app".equals(parts[1]);
        if (userId != null && (topic || queue || app) && parts[0].isEmpty()) {
            int index = queue ? 3 : 2;
            Long gameId = parseGameId(parts[index + 1]);
            if (gameId != null && switch (parts[index]) {
                case "game" -> gameService.validateGamePlayer(gameId, userId);
                case "gobang" -> gobangService.validateGamePlayer(gameId, userId);
                case "mahjong" -> mahjongService.isSeated(gameId, userId);
                default -> false;
            }) return;
        }
        throw new AccessDeniedException("无权访问该消息目的地");
    }

    private static Long parseGameId(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Long getUserId(Map<String, Object> sessionAttributes) {
        if (sessionAttributes == null) {
            return null;
        }
        Object userId = sessionAttributes.get("userId");
        if (userId instanceof Long longValue) {
            return longValue;
        }
        if (userId instanceof Integer intValue) {
            return intValue.longValue();
        }
        return null;
    }

    /** STOMP 连接的用户：名字就是用户 ID，convertAndSendToUser 按它路由 */
    public record StompUserPrincipal(Long userId) implements Principal {
        @Override
        public String getName() {
            return String.valueOf(userId);
        }
    }
}
