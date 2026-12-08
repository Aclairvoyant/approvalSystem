import { mahjongWebSocket } from './mahjongWebsocket'
import { useUserStore } from '@/store/modules/user'
import { useGameStore } from '@/store/modules/game'
import { useGobangStore } from '@/store/modules/gobang'
import { useMahjongStore } from '@/store/modules/mahjong'

/**
 * 退出登录。除了清掉本地凭证，还要断开所有 STOMP 连接并清空游戏状态：
 * WebSocket 会话在握手时绑定了用户身份，不断开的话换账号登录后仍会以上一个用户的身份发消息。
 */
export function endSession(): void {
  useGameStore().disconnectWebSocket()
  useGobangStore().disconnectWebSocket()
  useMahjongStore().leaveRoomView()
  mahjongWebSocket.disconnect()
  useUserStore().clearUserInfo()
}
