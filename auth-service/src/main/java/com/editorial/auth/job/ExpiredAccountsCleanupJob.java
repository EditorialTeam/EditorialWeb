package com.editorial.auth.job;

import com.editorial.auth.service.account.AccountService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpiredAccountsCleanupJob {
    private final AccountService accountService;

    public ExpiredAccountsCleanupJob(AccountService accountService) {
        this.accountService = accountService;
    }

    @Scheduled(fixedDelay = 300_000)
    public void runCleanupJob() {
        accountService.cleanUpExpiredAccounts();
    }
}
