package com.commerce.platform.payments.api;

import com.commerce.platform.payments.domain.RefundReason;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** lines boş olabilir (yalnızca kargo iadesi için includeShipping=true). Boş ve kargosuz istek 409 NOTHING_TO_REFUND. */
public record RefundItemsRequest(@Size(max = 100) List<@Valid RefundLineInput> lines, boolean includeShipping,
                                 @NotNull RefundReason reason, @Size(max = 500) String note) {}
