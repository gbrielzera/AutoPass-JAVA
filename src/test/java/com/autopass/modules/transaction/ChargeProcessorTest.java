package com.autopass.modules.transaction;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.partner.entity.Partner;
import com.autopass.modules.partner.enums.PartnerStatus;
import com.autopass.modules.partner.enums.PartnerType;
import com.autopass.modules.partner.repository.PartnerRepository;
import com.autopass.modules.tag.entity.Tag;
import com.autopass.modules.tag.repository.TagRepository;
import com.autopass.modules.transaction.dto.ChargeRequest;
import com.autopass.modules.transaction.dto.ChargeResult;
import com.autopass.modules.transaction.entity.Transaction;
import com.autopass.modules.transaction.enums.RejectionReason;
import com.autopass.modules.transaction.enums.TransactionStatus;
import com.autopass.modules.transaction.repository.TransactionRepository;
import com.autopass.modules.transaction.service.ChargeProcessor;
import com.autopass.modules.user.entity.User;
import com.autopass.modules.user.enums.Role;
import com.autopass.modules.vehicle.entity.Vehicle;
import com.autopass.modules.vehicle.enums.VehicleType;
import com.autopass.modules.wallet.entity.Wallet;
import com.autopass.modules.wallet.repository.WalletRepository;
import com.autopass.modules.wallet.service.WalletService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import com.autopass.modules.transaction.event.ChargeProcessedEvent;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChargeProcessorTest {

    private static final String KEY = "idem-key-0001";

    @Mock PartnerRepository partners;
    @Mock TagRepository tags;
    @Mock WalletRepository wallets;
    @Mock TransactionRepository transactions;
    @Mock WalletService walletService;
    @Mock ApplicationEventPublisher events;
    @InjectMocks ChargeProcessor processor;

    private Partner partner;
    private User owner;
    private Vehicle vehicle;
    private Tag tag;
    private Wallet wallet;

    @BeforeEach
    void setUp() {
        partner = new Partner("Pedagio Norte", "11222333000181", PartnerType.TOLL, "ptn_x");
        ReflectionTestUtils.setField(partner, "id", 7L);
        owner = new User("Maria", "maria@example.com", "hash", "52998224725", Role.DRIVER);
        ReflectionTestUtils.setField(owner, "id", 1L);
        vehicle = new Vehicle(owner, "ABC1D23", "Gol", "VW", "Prata", VehicleType.CAR);
        tag = new Tag(vehicle, "TAG-000001");
        wallet = new Wallet(owner);
        ReflectionTestUtils.setField(wallet, "id", 3L);
        wallet.credit(new BigDecimal("20.00"), "top-up", null);
    }

    private static ChargeRequest request(String tagCode, String amount, String reference) {
        return new ChargeRequest(tagCode, new BigDecimal(amount), "Pedagio", reference);
    }

    private void stubHappyPath() {
        when(partners.findById(7L)).thenReturn(Optional.of(partner));
        when(transactions.findByPartnerIdAndIdempotencyKey(7L, KEY)).thenReturn(Optional.empty());
        when(transactions.existsByPartnerIdAndExternalReferenceAndStatus(eq(7L), anyString(), any())).thenReturn(false);
        when(tags.findByCodeWithOwner("TAG-000001")).thenReturn(Optional.of(tag));
        when(wallets.findIdByUserId(1L)).thenReturn(Optional.of(3L));
        when(transactions.save(any(Transaction.class))).thenAnswer(inv -> {
            Transaction t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 500L);
            return t;
        });
    }

    @Test
    void approvesAndDebitsTheLockedWallet() {
        stubHappyPath();
        when(walletService.lockForUpdate(3L)).thenReturn(wallet);

        ChargeResult result = processor.process(7L, KEY, request("tag-000001", "15.00", "ref-1"));

        assertThat(result.replayed()).isFalse();
        assertThat(result.transaction().status()).isEqualTo(TransactionStatus.APPROVED);
        verify(walletService).recordDebit(eq(wallet), eq(new BigDecimal("15.00")), anyString(), eq(500L));

        ArgumentCaptor<ChargeProcessedEvent> published = ArgumentCaptor.forClass(ChargeProcessedEvent.class);
        verify(events).publishEvent(published.capture());
        assertThat(published.getValue().status()).isEqualTo(TransactionStatus.APPROVED);
        assertThat(published.getValue().userId()).isEqualTo(1L);
        assertThat(published.getValue().transactionId()).isEqualTo(500L);
        assertThat(published.getValue().partnerName()).isEqualTo("Pedagio Norte");
    }

    @Test
    void rejectionsOfAKnownOwnerArePublishedToo() {
        stubHappyPath();
        when(walletService.lockForUpdate(3L)).thenReturn(wallet);

        processor.process(7L, KEY, request("TAG-000001", "99.00", "ref-1"));

        ArgumentCaptor<ChargeProcessedEvent> published = ArgumentCaptor.forClass(ChargeProcessedEvent.class);
        verify(events).publishEvent(published.capture());
        assertThat(published.getValue().status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(published.getValue().rejectionReason()).isEqualTo(RejectionReason.INSUFFICIENT_BALANCE);
    }

    @Test
    void rejectsForInsufficientBalanceWithoutDebiting() {
        stubHappyPath();
        when(walletService.lockForUpdate(3L)).thenReturn(wallet);

        ChargeResult result = processor.process(7L, KEY, request("TAG-000001", "20.01", "ref-1"));

        assertThat(result.transaction().status()).isEqualTo(TransactionStatus.REJECTED);
        assertThat(result.transaction().rejectionReason()).isEqualTo(RejectionReason.INSUFFICIENT_BALANCE);
        verify(walletService, never()).recordDebit(any(), any(), anyString(), anyLong());
    }

    @Test
    void recordsUnknownTagAsRejectedWithoutTouchingAnyWallet() {
        when(partners.findById(7L)).thenReturn(Optional.of(partner));
        when(transactions.findByPartnerIdAndIdempotencyKey(7L, KEY)).thenReturn(Optional.empty());
        when(tags.findByCodeWithOwner("TAG-NOPE-01")).thenReturn(Optional.empty());
        when(transactions.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        ChargeResult result = processor.process(7L, KEY, request("TAG-NOPE-01", "5.00", "ref-1"));

        assertThat(result.transaction().rejectionReason()).isEqualTo(RejectionReason.TAG_NOT_FOUND);
        verify(walletService, never()).lockForUpdate(anyLong());
        verify(events, never()).publishEvent(any(Object.class));   // nobody to notify
    }

    @Test
    void rejectsBlockedAndInactiveTags() {
        stubHappyPath();
        tag.block();
        assertThat(processor.process(7L, KEY, request("TAG-000001", "5.00", "ref-1")).transaction().rejectionReason())
                .isEqualTo(RejectionReason.TAG_BLOCKED);

        tag.deactivate();
        assertThat(processor.process(7L, KEY, request("TAG-000001", "5.00", "ref-1")).transaction().rejectionReason())
                .isEqualTo(RejectionReason.TAG_INACTIVE);
        verify(walletService, never()).lockForUpdate(anyLong());
    }

    @Test
    void rejectsInactiveVehicleAndInactiveOwner() {
        stubHappyPath();
        vehicle.deactivate();
        assertThat(processor.process(7L, KEY, request("TAG-000001", "5.00", "ref-1")).transaction().rejectionReason())
                .isEqualTo(RejectionReason.VEHICLE_INACTIVE);

        owner.deactivate();
        ReflectionTestUtils.setField(vehicle, "status", com.autopass.modules.vehicle.enums.VehicleStatus.ACTIVE);
        assertThat(processor.process(7L, KEY, request("TAG-000001", "5.00", "ref-1")).transaction().rejectionReason())
                .isEqualTo(RejectionReason.OWNER_INACTIVE);
    }

    @Test
    void inactivePartnerCannotCharge() {
        ReflectionTestUtils.setField(partner, "status", PartnerStatus.INACTIVE);
        when(partners.findById(7L)).thenReturn(Optional.of(partner));

        assertThatThrownBy(() -> processor.process(7L, KEY, request("TAG-000001", "5.00", "ref-1")))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.PARTNER_INACTIVE);
        verify(transactions, never()).save(any());
    }

    @Test
    void sameKeyAndSameContentReplaysTheStoredTransaction() {
        stubHappyPath();
        when(walletService.lockForUpdate(3L)).thenReturn(wallet);
        // First call approves and stores; capture what was saved to play it back.
        ChargeRequest request = request("TAG-000001", "10.00", "ref-1");
        processor.process(7L, KEY, request);
        ArgumentCaptorHolder saved = ArgumentCaptorHolder.capture(transactions);

        when(transactions.findByPartnerIdAndIdempotencyKey(7L, KEY)).thenReturn(Optional.of(saved.transaction));
        ChargeResult replay = processor.process(7L, KEY, request("tag-000001", "10.0", "ref-1"));   // equivalent content

        assertThat(replay.replayed()).isTrue();
        assertThat(replay.transaction().id()).isEqualTo(500L);
        verify(walletService).lockForUpdate(3L);   // still only the first call locked and debited
        verify(events).publishEvent(any(ChargeProcessedEvent.class));   // and only the first one published
    }

    @Test
    void sameKeyWithDifferentContentIsRefused() {
        stubHappyPath();
        when(walletService.lockForUpdate(3L)).thenReturn(wallet);
        processor.process(7L, KEY, request("TAG-000001", "10.00", "ref-1"));
        ArgumentCaptorHolder saved = ArgumentCaptorHolder.capture(transactions);
        when(transactions.findByPartnerIdAndIdempotencyKey(7L, KEY)).thenReturn(Optional.of(saved.transaction));

        assertThatThrownBy(() -> processor.process(7L, KEY, request("TAG-000001", "11.00", "ref-1")))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void anAlreadyApprovedReferenceIsRefused() {
        when(partners.findById(7L)).thenReturn(Optional.of(partner));
        when(transactions.findByPartnerIdAndIdempotencyKey(7L, KEY)).thenReturn(Optional.empty());
        when(transactions.existsByPartnerIdAndExternalReferenceAndStatus(7L, "ref-1", TransactionStatus.APPROVED))
                .thenReturn(true);

        assertThatThrownBy(() -> processor.process(7L, KEY, request("TAG-000001", "5.00", "ref-1")))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.DUPLICATE_REFERENCE);
        verify(transactions, never()).save(any());
    }

    @Test
    void afterLosingARaceTheWinnersResultIsReturnedOrTheReferenceIsReportedDuplicate() {
        ChargeRequest request = request("TAG-000001", "10.00", "ref-1");
        when(transactions.findByPartnerIdAndIdempotencyKey(7L, KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> processor.resolveAfterRace(7L, KEY, request))
                .extracting(e -> ((BusinessException) e).getCode()).isEqualTo(ErrorCode.DUPLICATE_REFERENCE);
    }

    /** Small helper to fetch the Transaction the processor handed to the repository. */
    private record ArgumentCaptorHolder(Transaction transaction) {
        static ArgumentCaptorHolder capture(TransactionRepository repository) {
            org.mockito.ArgumentCaptor<Transaction> captor = org.mockito.ArgumentCaptor.forClass(Transaction.class);
            verify(repository).save(captor.capture());
            return new ArgumentCaptorHolder(captor.getValue());
        }
    }
}
