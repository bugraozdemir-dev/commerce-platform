package com.commerce.platform.identity;

import com.commerce.platform.shared.PostalAddress;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class CustomerDirectory {

    public record Contact(UUID id, String email, String firstName, String lastName) {}

    private final JdbcTemplate jdbc;

    CustomerDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Contact> contact(UUID customerId) {
        return jdbc.query("select id, email, first_name, last_name from customers where id = ?",
            (rs, i) -> new Contact(rs.getObject("id", UUID.class), rs.getString("email"),
                rs.getString("first_name"), rs.getString("last_name")), customerId).stream().findFirst();
    }

    /** Yalnızca müşterinin KENDİ kayıtlı adresi; başkasının adresi hiç bulunamaz. */
    public Optional<PostalAddress> address(UUID customerId, UUID addressId) {
        return jdbc.query("""
            select recipient_name, phone, province, district, neighborhood, address_line, postal_code
              from customer_addresses where id = ? and customer_id = ?
            """, (rs, i) -> new PostalAddress(rs.getString("recipient_name"), rs.getString("phone"),
            rs.getString("province"), rs.getString("district"), rs.getString("neighborhood"),
            rs.getString("address_line"), rs.getString("postal_code")), addressId, customerId).stream().findFirst();
    }
}
