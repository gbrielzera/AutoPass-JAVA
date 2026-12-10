package com.autopass.modules.transaction.service;

import com.autopass.common.exception.BusinessException;
import com.autopass.common.exception.ErrorCode;
import com.autopass.modules.transaction.dto.ChargeRequest;
import com.autopass.modules.transaction.dto.ChargeResult;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

/**
 * Entry point for partner charges. Intentionally <em>not</em> transactional: the work happens in
 * {@link ChargeProcessor}, and this class handles the one failure that can only be seen after that
 * transaction ended - losing a race against an identical concurrent request.
 */
@Service
public class ChargeService {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("^[A-Za-z0-9_-]{8,80}$");

    private final ChargeProcessor processor;

    public ChargeService(ChargeProcessor processor) {
        this.processor = processor;
    }

    public ChargeResult charge(Long partnerId, String idempotencyKey, ChargeRequest request) {
        if (idempotencyKey == null || !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Idempotency-Key deve ter de 8 a 80 caracteres (letras, dígitos, '-' ou '_').");
        }
        try {
            return processor.process(partnerId, idempotencyKey, request);
        } catch (DataIntegrityViolationException raced) {
            // Everything the loser did was rolled back; answer with what the winner committed.
            return processor.resolveAfterRace(partnerId, idempotencyKey, request);
        }
    }
}
