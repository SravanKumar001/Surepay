package com.surepay.checkout.repo;

import com.surepay.checkout.domain.PaymentLinkRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentLinkRepository {

	private static final String COLUMNS =
			"id, merchant_id, slug, title, description, amount, currency, active, created_at, updated_at";

	private final JdbcClient jdbc;

	public PaymentLinkRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String slug, String title, String description, long amount) {
		jdbc.sql("insert into payment_links (id, merchant_id, slug, title, description, amount, currency) "
						+ "values (:id, :merchantId, :slug, :title, :description, :amount, 'INR')")
				.param("id", id).param("merchantId", merchantId).param("slug", slug).param("title", title)
				.param("description", description).param("amount", amount)
				.update();
	}

	public Optional<PaymentLinkRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from payment_links where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(PaymentLinkRow.class)
				.optional();
	}

	public Optional<PaymentLinkRow> findBySlug(String slug) {
		return jdbc.sql("select " + COLUMNS + " from payment_links where slug = :slug")
				.param("slug", slug)
				.query(PaymentLinkRow.class)
				.optional();
	}

	public List<PaymentLinkRow> listForMerchant(String merchantId) {
		return jdbc.sql("select " + COLUMNS + " from payment_links where merchant_id = :merchantId "
						+ "order by created_at desc")
				.param("merchantId", merchantId)
				.query(PaymentLinkRow.class)
				.list();
	}

	public boolean update(String merchantId, String id, String title, String description, boolean active) {
		int rows = jdbc.sql("update payment_links set title = :title, description = :description, "
						+ "active = :active, updated_at = now() where merchant_id = :merchantId and id = :id")
				.param("title", title).param("description", description).param("active", active)
				.param("merchantId", merchantId).param("id", id)
				.update();
		return rows == 1;
	}

	/** docs/PRODUCT.md FR-LINK.4: successful payment count and total, computed from payments. */
	public record Stats(long successfulCount, long successfulTotal) {
	}

	public Stats statsFor(String linkId) {
		return jdbc.sql("select count(*) as successful_count, coalesce(sum(p.amount), 0) as successful_total "
						+ "from checkout_sessions cs join payments p on p.id = cs.payment_id "
						+ "where cs.payment_link_id = :linkId and p.status = 'succeeded'")
				.param("linkId", linkId)
				.query(Stats.class)
				.single();
	}
}
