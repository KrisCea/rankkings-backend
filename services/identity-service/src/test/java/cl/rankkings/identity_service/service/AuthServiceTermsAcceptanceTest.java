package cl.rankkings.identity_service.service;

import cl.rankkings.identity_service.client.CaptchaClient;
import cl.rankkings.identity_service.client.VerificationEmailClient;
import cl.rankkings.identity_service.dto.IdentityDtos.RegisterInput;
import cl.rankkings.identity_service.model.Account;
import cl.rankkings.identity_service.model.EmailVerification;
import cl.rankkings.identity_service.repository.AccountRepository;
import cl.rankkings.identity_service.repository.VerificationRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTermsAcceptanceTest {
    @Test
    void storesTheAcceptedTermsVersionAndTimestampWithTheNewAccount() {
        AccountRepository accounts = mock(AccountRepository.class);
        VerificationRepository verifications = mock(VerificationRepository.class);
        AuthService service = new AuthService(
                accounts,
                verifications,
                mock(CaptchaClient.class),
                mock(VerificationEmailClient.class),
                mock(SessionService.class)
        );
        when(accounts.existsByUsernameIgnoreCase("newuser")).thenReturn(false);
        when(accounts.existsByEmailIgnoreCase("new@example.com")).thenReturn(false);
        when(verifications.findByAccountId(org.mockito.ArgumentMatchers.anyString())).thenReturn(List.of());

        service.register(new RegisterInput("New User", "newuser", "new@example.com", "LongPassword123!", "captcha", true));

        ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(account.capture());
        assertEquals("1.0", account.getValue().getTermsVersion());
        assertNotNull(account.getValue().getTermsAcceptedAt());
        verify(verifications).save(org.mockito.ArgumentMatchers.any(EmailVerification.class));
    }

    @Test
    void refusesToCreateAnAccountWhenTermsWereNotAccepted() {
        CaptchaClient captcha = mock(CaptchaClient.class);
        AuthService service = new AuthService(
                mock(AccountRepository.class),
                mock(VerificationRepository.class),
                captcha,
                mock(VerificationEmailClient.class),
                mock(SessionService.class)
        );

        ResponseStatusException error = org.junit.jupiter.api.Assertions.assertThrows(
                ResponseStatusException.class,
                () -> service.register(new RegisterInput(
                        "New User", "newuser", "new@example.com", "LongPassword123!", "captcha", false))
        );

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(captcha, never()).verify(org.mockito.ArgumentMatchers.anyString());
    }
}
