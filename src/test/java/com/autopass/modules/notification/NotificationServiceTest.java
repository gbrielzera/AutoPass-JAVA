package com.autopass.modules.notification;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.notification.entity.Notification;
import com.autopass.modules.notification.enums.NotificationStatus;
import com.autopass.modules.notification.enums.NotificationType;
import com.autopass.modules.notification.repository.NotificationRepository;
import com.autopass.modules.notification.service.NotificationSender;
import com.autopass.modules.notification.service.NotificationService;
import com.autopass.modules.transaction.enums.RejectionReason;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.transaction.event.ChargeProcessedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock NotificationRepository repository;
    @Mock NotificationSender sender;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(repository, sender, 3, Duration.ofMinutes(1));
    }

    private static Notification stored(long id) {
        Notification n = new Notification(1L, 10L, NotificationType.CHARGE_APPROVED, "t", "m");
        ReflectionTestUtils.setField(n, "id", id);
        return n;
    }

    @Test
    void approvedEventBecomesAnApprovedNotificationWithFormattedAmount() {
        when(repository.saveAndFlush(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            ReflectionTestUtils.setField(n, "id", 9L);
            return n;
        });

        Long id = service.create(new ChargeProcessedEvent(10L, 1L, TransactionStatus.APPROVED, null,
                new BigDecimal("15.00"), "Pedagio Norte"));

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(id).isEqualTo(9L);
        assertThat(saved.getValue().getType()).isEqualTo(NotificationType.CHARGE_APPROVED);
        assertThat(saved.getValue().getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(saved.getValue().getUserId()).isEqualTo(1L);
        assertThat(saved.getValue().getMessage()).contains("15,00").contains("Pedagio Norte");
    }

    @Test
    void rejectedEventExplainsTheReason() {
        when(repository.saveAndFlush(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        service.create(new ChargeProcessedEvent(10L, 1L, TransactionStatus.REJECTED,
                RejectionReason.INSUFFICIENT_BALANCE, new BigDecimal("15.00"), "Pedagio Norte"));

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(NotificationType.CHARGE_REJECTED);
        assertThat(saved.getValue().getMessage()).contains("recusada").contains("Saldo insuficiente");
    }

    @Test
    void successfulDeliveryMarksTheNotificationSent() {
        Notification n = stored(5L);
        when(repository.findById(5L)).thenReturn(Optional.of(n));

        service.deliver(5L);

        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(n.getAttempts()).isEqualTo(1);
        assertThat(n.getSentAt()).isNotNull();
    }

    @Test
    void aFailingChannelIsRecordedNotPropagated() {
        Notification n = stored(5L);
        when(repository.findById(5L)).thenReturn(Optional.of(n));
        doThrow(new IllegalStateException("provider down")).when(sender).send(n);

        service.deliver(5L);   // must not throw

        assertThat(n.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(n.getAttempts()).isEqualTo(1);
        assertThat(n.getLastError()).isEqualTo("provider down");
    }

    @Test
    void deliveringTwiceNeverSendsTwice() {
        Notification n = stored(5L);
        when(repository.findById(5L)).thenReturn(Optional.of(n));

        service.deliver(5L);
        service.deliver(5L);

        verify(sender).send(n);
    }

    @Test
    void aFailedNotificationSucceedsOnRetry() {
        Notification n = stored(5L);
        when(repository.findById(5L)).thenReturn(Optional.of(n));
        when(repository.findRetryableIds(eq(3), eq(NotificationStatus.FAILED), eq(NotificationStatus.PENDING),
                any(Instant.class), any(Pageable.class))).thenReturn(List.of(5L));
        doThrow(new IllegalStateException("down")).doNothing().when(sender).send(n);

        service.deliver(5L);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.FAILED);

        assertThat(service.retryUndelivered()).isEqualTo(1);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(n.getAttempts()).isEqualTo(2);
    }

    @Test
    void readingSomeoneElsesNotificationLooksLikeItDoesNotExist() {
        when(repository.findByIdAndUserId(5L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(2L, 5L))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
        verify(repository, never()).save(any());
    }
}
