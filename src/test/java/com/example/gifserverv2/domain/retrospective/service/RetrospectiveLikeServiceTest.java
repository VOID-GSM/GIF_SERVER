package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 없는 행의 DELETE가 만드는 갭 락 데드락은 H2에서 재현되지 않아, DELETE를 부르지 않는지로 확인한다
@ExtendWith(MockitoExtension.class)
class RetrospectiveLikeServiceTest {

    @Mock RetrospectiveAccessGuard accessGuard;
    @Mock RetrospectiveRepository retrospectiveRepository;
    @Mock RetrospectiveLikeJpaRepository likeRepository;
    @Mock RetrospectiveCommentJpaRepository commentRepository;
    @Mock RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    @Mock RetrospectiveReactionNotifier reactionNotifier;
    @InjectMocks RetrospectiveLikeService service;

    @Test
    void 좋아요가_없으면_DELETE_없이_추가한다() {
        Retrospective retrospective = Retrospective.builder().id(15L).userId(2L).build();
        when(retrospectiveRepository.findById(15L)).thenReturn(Optional.of(retrospective));

        assertThat(service.toggleLike(1L, 15L).liked()).isTrue();
        assertThat(retrospective.getLikeCount()).isEqualTo(1);

        verify(likeRepository).save(any());
        verify(likeRepository, never()).deleteByRetrospectiveIdAndUserId(any(), any());
    }

    @Test
    void 댓글_좋아요가_없으면_DELETE_없이_추가한다() {
        when(commentRepository.findById(10L))
                .thenReturn(Optional.of(new RetrospectiveCommentJpaEntity(15L, 2L, "작성자", "댓글")));

        assertThat(service.toggleCommentLike(1L, 15L, 10L).liked()).isTrue();

        verify(commentLikeRepository).save(any());
        verify(commentLikeRepository, never()).deleteByCommentIdAndUserId(any(), any());
    }
}
