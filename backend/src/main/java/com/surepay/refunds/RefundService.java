package com.surepay.refunds;

import com.surepay.ledger.LedgerPostingService;
import com.surepay.ledger.SourceType;
import com.surepay.payments.PaymentService;
import com.surepay.refunds.domain.RefundRow;
import com.surepay.refunds.repo.RefundRepository;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.web.ApiException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Full and partial refunds on succeeded payments (docs/PRODUCT.md FR-REF;
 * docs/ARCHITECTURE.md section 6 "Refunds lock the payment row ..."). The
 * payment row's lock and its {@code amount_refunded} bookkeeping stay in
 * {@code payments}, which owns that table; this service only adds the
 * refund row and posts the matching ledger transaction, in the same
 * transaction as the lock.
 */
@Service
public class RefundService {

	private final PaymentService paymentService;
	private final RefundRepository refunds;
	private final LedgerPostingService ledger;

	public RefundService(PaymentService paymentService, RefundRepository refunds, LedgerPostingService ledger) {
		this.paymentService = paymentService;
		this.refunds = refunds;
		this.ledger = ledger;
	}

	/** {@code amount} null means the full remaining amount (docs/ARCHITECTURE.md section 7). */
	@Transactional
	public RefundRow create(String merchantId, String paymentId, Long amount, String reason) {
		PaymentService.RefundApplication application = paymentService.applyRefund(merchantId, paymentId, amount);
		String id = IdGenerator.next("re");
		refunds.insert(id, merchantId, paymentId, application.amount(), reason);
		ledger.post(merchantId, SourceType.REFUND, id, paymentId, application.amount(), 0,
				application.payment().description());
		return refunds.findForMerchant(merchantId, id).orElseThrow();
	}

	public RefundRow get(String merchantId, String id) {
		return refunds.findForMerchant(merchantId, id).orElseThrow(RefundService::notFound);
	}

	public List<RefundRow> list(String merchantId, String paymentId, String startingAfter, int limit) {
		return refunds.listForMerchant(merchantId, paymentId, startingAfter, limit);
	}

	private static ApiException notFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "Refund not found");
	}
}
