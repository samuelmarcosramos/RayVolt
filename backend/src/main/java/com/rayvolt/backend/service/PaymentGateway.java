package com.rayvolt.backend.service;

import com.rayvolt.backend.model.DepositHold;
import com.rayvolt.backend.model.DepositSettlement;
import java.math.BigDecimal;

public interface PaymentGateway {
    BigDecimal depositAmount();
    DepositHold hold(Long riderId);
    DepositHold hold(Long riderId, BigDecimal amount);
    void attach(DepositHold hold, Long tripId);
    void release(Long tripId);
    void capture(Long tripId, BigDecimal amount);
    DepositSettlement settle(Long tripId, BigDecimal charges);
}
