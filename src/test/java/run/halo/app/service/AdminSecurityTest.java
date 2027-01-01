package run.halo.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import run.halo.app.cache.InMemoryCacheStore;
import run.halo.app.config.properties.HaloProperties;
import run.halo.app.exception.BadRequestException;
import run.halo.app.exception.ForbiddenException;
import run.halo.app.exception.ServiceException;
import run.halo.app.mail.MailService;
import run.halo.app.model.entity.User;
import run.halo.app.model.params.LoginParam;
import run.halo.app.model.params.ResetPasswordParam;
import run.halo.app.model.params.ResetPasswordSendCodeParam;
import run.halo.app.service.impl.AdminServiceImpl;

class AdminSecurityTest {

    @Test
    void shouldLockLoginAfterRepeatedFailures() {
        OptionService optionService = mock(OptionService.class);
        UserService userService = mock(UserService.class);
        MailService mailService = mock(MailService.class);
        ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
        InMemoryCacheStore cacheStore = new InMemoryCacheStore();
        AdminServiceImpl adminService = new AdminServiceImpl(optionService, userService,
            mailService, cacheStore, new HaloProperties(), eventPublisher);

        when(userService.getByUsernameOfNonNull(anyString()))
            .thenThrow(new run.halo.app.exception.NotFoundException("not found"));

        LoginParam loginParam = new LoginParam();
        loginParam.setUsername("admin");
        loginParam.setPassword("wrong");

        for (int i = 0; i < 10; i++) {
            assertThrows(BadRequestException.class, () -> adminService.authenticate(loginParam));
        }
        assertThrows(ForbiddenException.class, () -> adminService.authenticate(loginParam));
    }

    @Test
    void shouldInvalidateResetCodeAfterTooManyWrongAttempts() {
        OptionService optionService = mock(OptionService.class);
        UserService userService = mock(UserService.class);
        MailService mailService = mock(MailService.class);
        ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
        InMemoryCacheStore cacheStore = new InMemoryCacheStore();
        AdminServiceImpl adminService = new AdminServiceImpl(optionService, userService,
            mailService, cacheStore, new HaloProperties(), eventPublisher);

        User user = new User();
        user.setId(1);
        user.setUsername("admin");
        user.setEmail("admin@example.com");
        when(userService.verifyUser("admin", "admin@example.com")).thenReturn(true);
        when(userService.getCurrentUser()).thenReturn(Optional.of(user));
        when(optionService.getByPropertyOrDefault(any(), any(), any())).thenReturn(false);

        ResetPasswordSendCodeParam sendParam = new ResetPasswordSendCodeParam();
        sendParam.setUsername("admin");
        sendParam.setEmail("admin@example.com");
        assertThrows(ServiceException.class, () -> adminService.sendResetPasswordCode(sendParam));
        String code = cacheStore.getAny("halo.password.reset.code", String.class).orElse(null);
        assertEquals(6, code == null ? 0 : code.length());

        ResetPasswordParam resetParam = new ResetPasswordParam();
        resetParam.setUsername("admin");
        resetParam.setEmail("admin@example.com");
        resetParam.setCode("000000".equals(code) ? "111111" : "000000");
        resetParam.setPassword("new-password");

        for (int i = 0; i < 5; i++) {
            assertThrows(ServiceException.class,
                () -> adminService.resetPasswordByCode(resetParam));
        }
        assertThrows(ServiceException.class, () -> adminService.resetPasswordByCode(resetParam));
        assertEquals(Optional.empty(), cacheStore.getAny("halo.password.reset.code", String.class));
    }
}
