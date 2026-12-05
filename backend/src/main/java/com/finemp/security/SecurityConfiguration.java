package com.finemp.security;

import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import com.finemp.accounting.source.AccountingSourceRepository;
import com.finemp.access.CompanyPermissionAuthorizationService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import com.finemp.access.CompanyPermission;
import com.finemp.finance.entry.EntryCommandAuthorizationManager;
import com.finemp.finance.entry.FinancialEntryPayloadLimitFilter;
import com.finemp.finance.transfer.BankTransferCommandAuthorizationManager;
import com.finemp.finance.transfer.BankTransferPayloadLimitFilter;
import com.finemp.finance.period.PeriodCommandAuthorizationManager;
import com.finemp.finance.period.PeriodPayloadLimitFilter;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

        @Bean
        SecurityFilterChain securityFilterChain(
                        HttpSecurity http,
                        SecurityContextRepository securityContextRepository,
                        SessionAccountStateValidator sessionAccountStateValidator,
                        QuestorImportAuthorizationManager questorImportAuthorizationManager,
                        ObjectProvider<AccountingFileImportAuthorizationManager> accountingFileImportAuthorizationManagerProvider,
                        EntryCommandAuthorizationManager financialCommands,
                        BankTransferCommandAuthorizationManager transferCommands,
                        @org.springframework.beans.factory.annotation.Qualifier("periodCloseAuthorizationManager") PeriodCommandAuthorizationManager periodClose,
                        @org.springframework.beans.factory.annotation.Qualifier("periodReopenAuthorizationManager") PeriodCommandAuthorizationManager periodReopen,
                        CompanyPermissionAuthorizationManagerFactory permissionAuthorizationManagerFactory)
                        throws Exception {

                AccountingFileImportAuthorizationManager realAccountingFileImportAuthorizationManager =
                                accountingFileImportAuthorizationManagerProvider.getIfAvailable();
                AuthorizationManager<RequestAuthorizationContext> accountingFileImportAuthorizationManager =
                                realAccountingFileImportAuthorizationManager != null
                                                ? realAccountingFileImportAuthorizationManager
                                                : (authentication, context) -> new AuthorizationDecision(false);

                http
                                .addFilterAfter(new SessionCredentialsFilter(sessionAccountStateValidator),
                                                SecurityContextHolderFilter.class)
                                .authorizeHttpRequests(authorize -> authorize
                                                .requestMatchers(
                                                                "/api/auth/login",
                                                                "/api/auth/csrf",
                                                                "/api/auth/activate",
                                                                "/api/auth/password-reset/request",
                                                                "/api/auth/password-reset/complete",
                                                                "/actuator/health")
                                                .permitAll()

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/accounting-sources/{accountingSourceId}/questor-import")
                                                .access(questorImportAuthorizationManager)

                                                .requestMatchers(
                                                                "/api/accounting-sources/{accountingSourceId}/sync-runs/**",
                                                                "/api/accounting-sources/{accountingSourceId}/sync-schedule")
                                                .access(questorImportAuthorizationManager)

                                                .requestMatchers(
                                                                "/api/accounting-sources/{accountingSourceId}/file-imports/**")
                                                .access(accountingFileImportAuthorizationManager)

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/accounting-file-import/source")
                                                .access(permissionAuthorizationManagerFactory.forFreshPermission(
                                                                CompanyPermission.ACCOUNTING_IMPORT_MANAGE))

                                                .requestMatchers(HttpMethod.PUT,
                                                                "/api/companies/{companyId}/accounting-accounts/{accountId}/classification")
                                                .access(permissionAuthorizationManagerFactory.forPermission(
                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/dre-classifications")
                                                .access(permissionAuthorizationManagerFactory.forFreshPermission(
                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/accounting-classification-import/**")
                                                .access(permissionAuthorizationManagerFactory.forFreshPermission(
                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE))

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/accounting-movements",
                                                                "/api/companies/{companyId}/accounting-movements/search")
                                                .access(permissionAuthorizationManagerFactory.forFreshPermission(
                                                                CompanyPermission.ACCOUNTING_MOVEMENT_VIEW))

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/accounting-accounts",
                                                                "/api/companies/{companyId}/accounting-accounts/classifications")
                                                .access(org.springframework.security.authorization.AuthorizationManagers.anyOf(
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_VIEW),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)))

                                                // Leitura v2 (#474): plano completo segue a permissão do plano importado;
                                                // valores (totais D/C) e catálogo técnico seguem a do razão.
                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/accounting-chart")
                                                .access(org.springframework.security.authorization.AuthorizationManagers.anyOf(
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_VIEW),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)))

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/accounting-debit-credit-totals",
                                                                "/api/companies/{companyId}/accounting-trial-balance",
                                                                "/api/companies/{companyId}/accounting-trial-balance-periods",
                                                                "/api/companies/{companyId}/accounting-origin-catalog")
                                                .access(permissionAuthorizationManagerFactory.forFreshPermission(
                                                                CompanyPermission.ACCOUNTING_MOVEMENT_VIEW))

                                                // Cobertura só expõe datas: serve às telas de plano e de razão.
                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/accounting-dataset-coverage")
                                                .access(org.springframework.security.authorization.AuthorizationManagers.anyOf(
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNTING_MOVEMENT_VIEW),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_VIEW),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)))

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/accounting-sources/readable")
                                                .access(org.springframework.security.authorization.AuthorizationManagers.anyOf(
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNTING_MOVEMENT_VIEW),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_VIEW),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.DRE_VIEW),
                                                                permissionAuthorizationManagerFactory.forFreshPermission(
                                                                                CompanyPermission.ACCOUNTING_IMPORT_MANAGE)))

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/accounting-sources")
                                                .access(permissionAuthorizationManagerFactory.forPermission(
                                                                CompanyPermission.QUESTOR_SYNC))

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/dre")
                                                .access(
                                                                permissionAuthorizationManagerFactory
                                                                                .forFreshPermission(
                                                                                                CompanyPermission.DRE_VIEW))

                                                // Financial services enforce fresh company permissions and ownership.
                                                // Keep this route explicit: unrelated company paths remain denied.
                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/financial-reports/open-titles/aging",
                                                                "/api/companies/{companyId}/financial-reports/open-titles",
                                                                "/api/companies/{companyId}/financial-reports/open-titles/by-partner",
                                                                "/api/companies/{companyId}/financial-reports/monthly-cash-totals",
                                                                "/api/companies/{companyId}/financial-reports/monthly-cash-totals/titles",
                                                                "/api/companies/{companyId}/financial-reports/monthly-cash-totals/by-category",
                                                                "/api/companies/{companyId}/financial-reports/monthly-cash-flow",
                                                                "/api/companies/{companyId}/financial-reports/presentation-snapshot",
                                                                "/api/companies/{companyId}/financial-reports/operational-dre",
                                                                "/api/companies/{companyId}/financial-reports/operational-dre/effects",
                                                                "/api/companies/{companyId}/financial-reports/operational-dre/statement",
                                                                "/api/companies/{companyId}/financial-reports/daily-cash-totals",
                                                                "/api/companies/{companyId}/financial-reports/account-balances",
                                                                "/api/companies/{companyId}/financial-reports/account-balances/historical",
                                                                "/api/companies/{companyId}/financial-reports/managerial-balance-sheet",
                                                                "/api/companies/{companyId}/financial-reports/financial-indicators",
                                                                "/api/companies/{companyId}/financial-reports/received-by-method",
                                                                "/api/companies/{companyId}/financial-reports/cash-vs-dre",
                                                                "/api/companies/{companyId}/financial-reports/working-capital-cycle",
                                                                "/api/companies/{companyId}/financial-reports/working-capital-cycle/evolution",
                                                                "/api/companies/{companyId}/financial-reports/working-capital-settings",
                                                                "/api/companies/{companyId}/financial-reports/working-capital",
                                                                "/api/companies/{companyId}/financial-reports/diagnostics")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.PUT,
                                                                "/api/companies/{companyId}/financial-reports/working-capital-settings")
                                                .access(permissionAuthorizationManagerFactory.forFreshPermission(
                                                                CompanyPermission.FINANCIAL_ENTRY_MANAGE))

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/profile")
                                                .authenticated()
                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/audit-events")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/planning/meetings",
                                                                "/api/companies/{companyId}/planning/meetings/{meetingId}",
                                                                "/api/companies/{companyId}/goals",
                                                                "/api/companies/{companyId}/goals/{goalId}",
                                                                "/api/companies/{companyId}/goals/{goalId}/measurements",
                                                                "/api/companies/{companyId}/action-plans",
                                                                "/api/companies/{companyId}/action-plans/{actionId}",
                                                                "/api/companies/{companyId}/action-plans/{actionId}/completion")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/statement-items/{statementId}/candidates")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/bank-accounts/{bankId}/statement-items")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/bank-accounts/{bankId}/statement-previews",
                                                                "/api/companies/{companyId}/bank-accounts/{bankId}/statement-imports")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/bank-accounts",
                                                                "/api/companies/{companyId}/bank-accounts/{bankId}")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/business-partners",
                                                                "/api/companies/{companyId}/business-partners/{partnerId}",
                                                                "/api/companies/{companyId}/business-partners/import/preview",
                                                                "/api/companies/{companyId}/business-partners/import/apply")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/contracts",
                                                                "/api/companies/{companyId}/contracts/partners",
                                                                "/api/companies/{companyId}/contracts/billing-occurrences/generations",
                                                                "/api/companies/{companyId}/contracts/billing-occurrences/{occurrenceId}/financial-entry",
                                                                "/api/companies/{companyId}/contracts/{contractId}",
                                                                "/api/companies/{companyId}/contracts/{contractId}/closure",
                                                                "/api/companies/{companyId}/contracts/{contractId}/adjustments")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/service-invoices",
                                                                "/api/companies/{companyId}/service-invoices/partners",
                                                                "/api/companies/{companyId}/service-invoices/{invoiceId}",
                                                                "/api/companies/{companyId}/service-invoices/{invoiceId}/issuance",
                                                                "/api/companies/{companyId}/service-invoices/{invoiceId}/cancellation")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/debts",
                                                                "/api/companies/{companyId}/debts/partners",
                                                                "/api/companies/{companyId}/debts/overview",
                                                                "/api/companies/{companyId}/debts/schedule",
                                                                "/api/companies/{companyId}/debts/{debtId}",
                                                                "/api/companies/{companyId}/debts/{debtId}/schedule")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/opportunities",
                                                                "/api/companies/{companyId}/opportunities/{opportunityId}",
                                                                "/api/companies/{companyId}/opportunities/{opportunityId}/stage",
                                                                "/api/companies/{companyId}/opportunities/{opportunityId}/status",
                                                                "/api/companies/{companyId}/sales-activities",
                                                                "/api/companies/{companyId}/sales-activities/{activityId}",
                                                                "/api/companies/{companyId}/sales-activities/{activityId}/completion",
                                                                "/api/companies/{companyId}/sales/partners",
                                                                "/api/companies/{companyId}/sales/partners/{partnerId}/profile",
                                                                "/api/companies/{companyId}/sales/indicators")
                                                .authenticated()


                                                .requestMatchers(
                                                                "/api/companies/{companyId}/assets",
                                                                "/api/companies/{companyId}/assets/summary",
                                                                "/api/companies/{companyId}/assets/import/preview",
                                                                "/api/companies/{companyId}/assets/import/apply",
                                                                "/api/companies/{companyId}/assets/{assetId}",
                                                                "/api/companies/{companyId}/assets/{assetId}/maintenances",
                                                                "/api/companies/{companyId}/assets/{assetId}/maintenances/{maintenanceId}",
                                                                "/api/companies/{companyId}/assets/{assetId}/disposal",
                                                                "/api/companies/{companyId}/assets/{assetId}/disposal/reversal")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/managerial-balance/adjustments",
                                                                "/api/companies/{companyId}/managerial-balance/adjustments/{adjustmentId}",
                                                                "/api/companies/{companyId}/managerial-balance/adjustments/{adjustmentId}/activate",
                                                                "/api/companies/{companyId}/managerial-balance/adjustments/{adjustmentId}/deactivate")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/inventory/products",
                                                                "/api/companies/{companyId}/inventory/products/{productId}",
                                                                "/api/companies/{companyId}/inventory/products/{productId}/deactivate",
                                                                "/api/companies/{companyId}/inventory/products/import/preview",
                                                                "/api/companies/{companyId}/inventory/products/import/apply",
                                                                "/api/companies/{companyId}/inventory/adjustments",
                                                                "/api/companies/{companyId}/inventory/adjustments/{adjustmentId}",
                                                                "/api/companies/{companyId}/inventory/kardex")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/job-positions",
                                                                "/api/companies/{companyId}/job-positions/{positionId}",
                                                                "/api/companies/{companyId}/employees",
                                                                "/api/companies/{companyId}/employees/{employeeId}")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/implementation/signals")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/client-success/actions",
                                                                "/api/companies/{companyId}/client-success/actions/summary",
                                                                "/api/companies/{companyId}/client-success/actions/{actionId}",
                                                                "/api/companies/{companyId}/client-success/decisions",
                                                                "/api/companies/{companyId}/client-success/decisions/{decisionId}")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/closing-checklist",
                                                                "/api/companies/{companyId}/closing-checklist/{itemId}")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/result-centers",
                                                                "/api/companies/{companyId}/result-centers/{centerId}",
                                                                "/api/companies/{companyId}/result-centers/import/preview",
                                                                "/api/companies/{companyId}/result-centers/import/apply")
                                                .authenticated()

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/financial-categories",
                                                                "/api/companies/{companyId}/financial-categories/{categoryId}",
                                                                "/api/companies/{companyId}/financial-categories/{groupId}/subcategories",
                                                                "/api/companies/{companyId}/financial-categories/{categoryId}/rename")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/bank-transfers",
                                                                "/api/companies/{companyId}/bank-transfers/{transferId}")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/financial-entries",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/withholdings",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/withholdings/{id}",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/withholdings/{id}/history")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/companies/{companyId}/financial-periods",
                                                                "/api/companies/{companyId}/financial-periods/{period}",
                                                                "/api/companies/{companyId}/financial-periods/{period}/history")
                                                .authenticated()

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/financial-periods/{period}/closures")
                                                .access(periodClose)

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/financial-periods/{period}/reopenings")
                                                .access(periodReopen)

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/bank-transfers")
                                                .access(transferCommands)

                                                .requestMatchers(HttpMethod.DELETE,
                                                                "/api/companies/{companyId}/bank-transfers/{transferId}")
                                                .access(transferCommands)

                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/companies/{companyId}/financial-entries",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/withholdings",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/withholdings/{id}/deletions",
                                                                "/api/companies/{companyId}/statement-items/{statementId}/ignore",
                                                                "/api/companies/{companyId}/statement-items/{statementId}/ignore-reversals",
                                                                "/api/companies/{companyId}/statement-items/{statementId}/reconcile",
                                                                "/api/companies/{companyId}/statement-items/{statementId}/unreconcile",
                                                                "/api/companies/{companyId}/statement-items/{statementId}/create-entry",
                                                                "/api/companies/{companyId}/financial-entry-series/monthly",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/settlements",
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/settlement-reversals")
                                                .access(financialCommands)

                                                .requestMatchers(HttpMethod.PUT,
                                                                "/api/companies/{companyId}/financial-entries/{entryId}")
                                                .access(financialCommands)

                                                .requestMatchers(HttpMethod.PUT,
                                                                "/api/companies/{companyId}/financial-entries/{entryId}/withholdings/{id}")
                                                .access(financialCommands)

                                                .requestMatchers(HttpMethod.DELETE,
                                                                "/api/companies/{companyId}/financial-entries/{entryId}")
                                                .access(financialCommands)

                                                .requestMatchers(
                                                                "/api/companies/{companyId}/**")
                                                .denyAll()

                                                .anyRequest()
                                                .authenticated())
                                .securityContext(context -> context
                                                .securityContextRepository(
                                                                securityContextRepository))
                                .exceptionHandling(exception -> exception
                                                .authenticationEntryPoint(
                                                                new HttpStatusEntryPoint(
                                                                                HttpStatus.UNAUTHORIZED)))
                                .logout(logout -> logout
                                                .logoutUrl("/api/auth/logout")
                                                .logoutSuccessHandler(
                                                                new HttpStatusReturningLogoutSuccessHandler(
                                                                                HttpStatus.NO_CONTENT))
                                                .invalidateHttpSession(true)
                                                .clearAuthentication(true)
                                                .deleteCookies("JSESSIONID"));

                if (financialCommands.isEnabled())
                        http.addFilterAfter(new FinancialEntryPayloadLimitFilter(65536, 4), AuthorizationFilter.class);
                if (transferCommands.isEnabled())
                        http.addFilterAfter(new BankTransferPayloadLimitFilter(65536, 4), AuthorizationFilter.class);
                if (periodClose.isEnabled())
                        http.addFilterAfter(new PeriodPayloadLimitFilter(65536, 4), AuthorizationFilter.class);
                return http.build();
        }

        @Bean
        EntryCommandAuthorizationManager financialEntryCommandAuthorizationManager(
                        CompanyPermissionAuthorizationService permissions,
                        @Value("${finemp.finance.entries.enabled:false}") boolean entriesEnabled,
                        @Value("${finemp.finance.entries.commands.enabled:false}") boolean commandsEnabled) {
                return new EntryCommandAuthorizationManager(permissions, entriesEnabled, commandsEnabled);
        }

        @Bean
        BankTransferCommandAuthorizationManager bankTransferCommandAuthorizationManager(
                        CompanyPermissionAuthorizationService permissions,
                        @Value("${finemp.finance.transfers.enabled:false}") boolean transfersEnabled,
                        @Value("${finemp.finance.transfers.commands.enabled:false}") boolean commandsEnabled) {
                return new BankTransferCommandAuthorizationManager(permissions, transfersEnabled, commandsEnabled);
        }

        @Bean
        PeriodCommandAuthorizationManager periodCloseAuthorizationManager(CompanyPermissionAuthorizationService permissions,
                        @Value("${finemp.finance.periods.enabled:false}") boolean enabled,
                        @Value("${finemp.finance.periods.commands.enabled:false}") boolean commandsEnabled) {
                return new PeriodCommandAuthorizationManager(permissions,CompanyPermission.FINANCIAL_PERIOD_CLOSE,enabled,commandsEnabled);
        }

        @Bean
        PeriodCommandAuthorizationManager periodReopenAuthorizationManager(CompanyPermissionAuthorizationService permissions,
                        @Value("${finemp.finance.periods.enabled:false}") boolean enabled,
                        @Value("${finemp.finance.periods.commands.enabled:false}") boolean commandsEnabled) {
                return new PeriodCommandAuthorizationManager(permissions,CompanyPermission.FINANCIAL_PERIOD_REOPEN,enabled,commandsEnabled);
        }

        @Bean
        QuestorImportAuthorizationManager questorImportAuthorizationManager(
                        AccountingSourceRepository sources, CompanyPermissionAuthorizationService permissions) {
                return new QuestorImportAuthorizationManager(sources, permissions);
        }

        @Bean
        AuthenticationManager authenticationManager(
                        UserDetailsService userDetailsService,
                        PasswordEncoder passwordEncoder) {

                DaoAuthenticationProvider authenticationProvider = new DaoAuthenticationProvider(userDetailsService);

                authenticationProvider.setPasswordEncoder(passwordEncoder);

                return new ProviderManager(authenticationProvider);
        }

        @Bean
        SecurityContextRepository securityContextRepository() {
                return new HttpSessionSecurityContextRepository();
        }

        @Bean
        PasswordEncoder passwordEncoder() {
                return PasswordEncoderFactories
                                .createDelegatingPasswordEncoder();
        }
}
