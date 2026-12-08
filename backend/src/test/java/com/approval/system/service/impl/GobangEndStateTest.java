package com.approval.system.service.impl;

import com.approval.system.common.enums.GameStatusEnum;
import com.approval.system.common.exception.BusinessException;
import com.approval.system.entity.*;
import com.approval.system.mapper.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GobangEndStateTest {
    final GobangServiceImpl service = new GobangServiceImpl();
    final GobangGameMapper games = mock(GobangGameMapper.class);
    final GobangMoveMapper moves = mock(GobangMoveMapper.class);
    final GobangUndoRequestMapper undos = mock(GobangUndoRequestMapper.class);
    final ObjectMapper json = new ObjectMapper();
    final GobangEngineImpl engine = new GobangEngineImpl();
    final GobangGame game = GobangGame.builder().id(1L).blackPlayerId(10L).whitePlayerId(20L)
            .gameStatus(GameStatusEnum.PLAYING.getCode()).currentTurn(1).build();

    @BeforeEach
    void prepare() {
        service.setGobangGameMapper(games);
        service.setGobangMoveMapper(moves);
        service.setGobangUndoRequestMapper(undos);
        service.setGobangEngine(engine);
        service.setObjectMapper(json);
        when(games.selectOne(any())).thenReturn(game);
    }

    @Test
    void pendingUndoPreventsAnotherStone() {
        when(undos.selectOne(any())).thenReturn(new GobangUndoRequest());
        assertThatThrownBy(() -> service.placeStone(1L, 10L, 0, 0)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(moves);
    }

    @Test
    void fillingLastCellWithoutFiveEndsInADraw() throws Exception {
        var board = engine.createEmptyBoard();
        for (int r = 0; r < board.size(); r++)
            for (int c = 0; c < board.get(r).size(); c++)
                board.get(r).set(c, (r + 2 * c) % 4 < 2 ? 1 : 2);
        board.get(0).set(0, 0);
        game.setBoardData(json.writeValueAsString(board));
        var response = service.placeStone(1L, 10L, 0, 0);
        assertThat(response.getGameStatus()).isEqualTo(GameStatusEnum.FINISHED.getCode());
        assertThat(response.getWinnerId()).isNull();
        assertThat(response.getEndedAt()).isNotNull();
        verify(moves).insert(any(GobangMove.class));
    }
}
