package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.PaymentStatus;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.CheckoutView;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InvitePaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** Razorpay checkout and its confirm, on a real Postgres with the real migrations. */
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({PaymentService.class, PaymentDbTest.TestConfig.class})
class PaymentDbTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @TestConfiguration
    @EnableConfigurationProperties(InvitationProperties.class)
    static class TestConfig {
        @Bean(name = "invitationClock")
        Clock invitationClock() {
            return Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);
        }
    }

    @MockBean private InvitationService invitationService;
    @MockBean private TemplateService templates;
    @MockBean private PublishService publishing;
    @MockBean private WalletService wallet;
    @MockBean private RazorpayGateway razorpay;
    @MockBean private VideoService videos;
    @MockBean private CardVideoService cardVideos;
    @Autowired private PaymentService service;
    @Autowired private InviteAccountRepository accounts;
    @Autowired private InvitePaymentRepository payments;

    @Test
    void theCheckoutsPaymentIdIsTheOneTheConfirmFinds() {
        InviteAccount account = new InviteAccount();
        account.setEmail("couple-" + UUID.randomUUID() + "@example.com");
        account.setCreatedAt(OffsetDateTime.now());
        account = accounts.save(account);
        when(razorpay.createOrder(anyLong(), anyString(), anyMap())).thenReturn("order_" + UUID.randomUUID().toString().substring(0, 8));
        when(razorpay.validSignature(anyString(), eq("pay_1"), eq("sig"))).thenReturn(true);

        CheckoutView checkout = service.checkoutWallet(account.getId(), 50_000);

        assertThat(payments.findById(checkout.paymentId())).as("the row keeps the id the browser was given").isPresent();
        assertThat(service.confirm(account.getId(), checkout.paymentId(), "pay_1", "sig").status()).isEqualTo(PaymentStatus.PAID);
    }
}
