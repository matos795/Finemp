import {
    Navigate,
    Route,
    Routes,
} from "react-router"
import { LoginPage } from "../../features/auth/pages/login-page"
import { ActivatePage } from "../../features/auth/pages/activate-page"
import { ForgotPasswordPage } from "../../features/auth/pages/forgot-password-page"
import { ResetPasswordPage } from "../../features/auth/pages/reset-password-page"
import { IDENTITY_PATHS } from "../../features/auth/lib/identity-flow"
import { ProtectedApp } from "../../features/auth/components/protected-app"
import { AppLayout } from "../../components/layout/app-layout"
import { DashboardPage } from "../../features/dashboard/pages/dashboard-page"
import { CompanyDetailsPage } from "../../features/companies/pages/company-details-page"
import { RequirePermission } from "../../features/auth/components/require-permission"
import { RequirePermissionGroups } from "../../features/auth/components/require-permission-groups"
import { RequirePlatformPermission } from "../../features/auth/components/require-platform-permission"
import { DrePage } from "../../features/dre/pages/dre-page"
import { BusinessPartnersPage } from "../../features/business-partners/pages/business-partners-page"
import { BUSINESS_PARTNER_READ_PERMISSIONS } from "../../features/business-partners/lib/business-partner-access"
import { BankAccountsPage } from "../../features/bank-accounts/pages/bank-accounts-page"
import { BankTransfersPage } from "../../features/bank-transfers/pages/bank-transfers-page"
import { FinancialCategoriesPage } from "../../features/financial-categories/pages/financial-categories-page"
import { FINANCIAL_CATEGORY_READ_PERMISSIONS } from "../../features/financial-categories/lib/financial-category-access"
import { StatementsPage } from "../../features/statements/pages/statements-page"
import { OpenTitlesPage } from "../../features/reports/pages/open-titles-page"
import { MonthlyCashFlowPage } from "../../features/reports/pages/monthly-cash-flow-page"
import { DailyCashFlowPage } from "../../features/reports/pages/daily-cash-flow-page"
import { CashFlowSchedulePage } from "../../features/reports/pages/cash-flow-schedule-page"
import { AccountBalancesPage } from "../../features/reports/pages/account-balances-page"
import { PresentationResultsPage } from "../../features/reports/pages/presentation-results-page"
import { CashVsOperationalDrePage } from "../../features/reports/pages/cash-vs-operational-dre-page"
import { ReceivedPaymentsByMethodPage } from "../../features/reports/pages/received-payments-by-method-page"
import { WorkingCapitalCyclePage } from "../../features/reports/pages/working-capital-cycle-page"
import { WorkingCapitalPage } from "../../features/reports/pages/working-capital-page"
import { ManagerialBalanceAdjustmentsPage } from "../../features/reports/pages/managerial-balance-adjustments-page"
import { ManagerialBalanceSheetPage } from "../../features/reports/pages/managerial-balance-sheet-page"
import { FinancialIndicatorsPage } from "../../features/reports/pages/financial-indicators-page"
import { ConsistencyDiagnosticsPage } from "../../features/reports/pages/consistency-diagnostics-page"
import { OperationalDrePage } from "../../features/operational-dre/pages/operational-dre-page"
import { PlatformAdminPage } from "../../features/platform-admin/pages/platform-admin-page"
import { PlatformUsersPage } from "../../features/platform-admin/pages/platform-users-page"
import { CompanyAuditTrailPage, PlatformActivityLogPage } from "../../features/audit/pages/audit-pages"
import { PlatformClientsPage } from "../../features/platform-admin/pages/platform-clients-page"
import { ResultCentersPage } from "../../features/result-centers/pages/result-centers-page"
import { FinancialPeriodsPage } from "../../features/financial-periods/pages/financial-periods-page"
import { FaqPage } from "../../features/help/pages/faq-page"
import { TutorialsPage } from "../../features/help/pages/tutorials-page"
import { ImportCenterPage } from "../../features/import-center/pages/import-center-page"
import { AccountingAccountsPage } from "../../features/accounting/pages/accounting-accounts-page"
import { AccountingMovementsPage } from "../../features/accounting/pages/accounting-movements-page"
import { CompaniesPage } from "../../features/companies/pages/companies-page"
import { FinancialEntriesPage } from "../../features/financial-entries/pages/financial-entries-page"
import { FINANCIAL_ENTRY_READ_PERMISSIONS } from "../../features/financial-entries/lib/financial-entry-access"
import { PlanningMeetingsPage } from "../../features/planning/pages/planning-meetings-page"
import { PlanningGoalsPage } from "../../features/planning/pages/planning-goals-page"
import { PlanningActionsPage } from "../../features/planning/pages/planning-actions-page"
import { ContractsPage } from "../../features/contracts/pages/contracts-page"
import { MonthlyContractBillingPage } from "../../features/contracts/pages/monthly-contract-billing-page"
import { ServiceInvoicesPage } from "../../features/billing/pages/service-invoices-page"
import { DebtOriginPage } from "../../features/debt/pages/debt-origin-page"
import { DebtPortfolioOverviewPage } from "../../features/debt/pages/debt-portfolio-overview-page"
import { DebtPortfolioSchedulePage } from "../../features/debt/pages/debt-portfolio-schedule-page"
import { SalesPipelinePage } from "../../features/sales/pages/sales-pipeline-page"
import { SalesActivitiesPage } from "../../features/sales/pages/sales-activities-page"
import { SalesPortfolioPage } from "../../features/sales/pages/sales-portfolio-page"
import { SalesIndicatorsPage } from "../../features/sales/pages/sales-indicators-page"
import { AssetsPage } from "../../features/assets/pages/assets-page"
import { InventoryKardexPage } from "../../features/inventory/pages/inventory-kardex-page"
import { InventoryProductsPage } from "../../features/inventory/pages/inventory-products-page"
import { EmployeesPage } from "../../features/people/pages/employees-page"
import { JobPositionsPage } from "../../features/people/pages/job-positions-page"
import { AreaHomeRedirect } from "../../features/accounting-area/components/area-home-redirect"
import { RequireAccountingArea } from "../../features/accounting-area/components/require-accounting-area"
import { ACCOUNTING_AREA_BASE_PATH } from "../../features/accounting-area/lib/accounting-screens"

export function AppRouter() {
    return (
        <Routes>
            {/* Públicas: funcionam sem sessão, fora de ProtectedApp. */}
            <Route
                path={IDENTITY_PATHS.login}
                element={<LoginPage />}
            />

            <Route
                path={IDENTITY_PATHS.activate}
                element={<ActivatePage />}
            />

            <Route
                path={IDENTITY_PATHS.forgotPassword}
                element={<ForgotPasswordPage />}
            />

            <Route
                path={IDENTITY_PATHS.resetPassword}
                element={<ResetPasswordPage />}
            />

            <Route element={<ProtectedApp />}>
                <Route element={<AppLayout />}>
                    <Route
                        index
                        element={<AreaHomeRedirect />}
                    />

                    <Route
                        path="/dashboard"
                        element={<DashboardPage />}
                    />

                    <Route
                        path="/company-details"
                        element={<CompanyDetailsPage />}
                    />

                    <Route
                        path="/admin"
                        element={
                            <RequirePlatformPermission
                                permission={[
                                    "ACCOUNTING_FIRM_VIEW",
                                    "ACCOUNTING_FIRM_CREATE",
                                    "PLATFORM_USER_MANAGE",
                                ]}
                            >
                                <PlatformAdminPage />
                            </RequirePlatformPermission>
                        }
                    />

                    <Route
                        path="/admin/users"
                        element={
                            <RequirePlatformPermission permission="PLATFORM_USER_MANAGE">
                                <PlatformUsersPage />
                            </RequirePlatformPermission>
                        }
                    />

                    <Route
                        path="/admin/activity-log"
                        element={
                            <RequirePlatformPermission permission="SYSTEM_ADMIN">
                                <PlatformActivityLogPage />
                            </RequirePlatformPermission>
                        }
                    />

                    <Route
                        path="/audit"
                        element={
                            <RequirePlatformPermission permission="SYSTEM_ADMIN">
                                <CompanyAuditTrailPage />
                            </RequirePlatformPermission>
                        }
                    />

                    <Route
                        path="/admin/clients"
                        element={
                            <RequirePlatformPermission permission="ACCOUNTING_FIRM_VIEW">
                                <PlatformClientsPage />
                            </RequirePlatformPermission>
                        }
                    />

                    <Route
                        path="/result-centers"
                        element={
                            <RequirePermission
                                permission={[
                                    "RESULT_CENTER_VIEW",
                                    "RESULT_CENTER_MANAGE",
                                ]}
                            >
                                <ResultCentersPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/financial-periods"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_PERIOD_VIEW",
                                    "FINANCIAL_PERIOD_CLOSE",
                                    "FINANCIAL_PERIOD_REOPEN",
                                ]}
                            >
                                <FinancialPeriodsPage />
                            </RequirePermission>
                        }
                    />

                    <Route path="/imports" element={<ImportCenterPage />} />

                    <Route path="/help/faq" element={<FaqPage />} />
                    <Route path="/help/tutorials" element={<TutorialsPage />} />

                    <Route
                        path="/accounting-accounts"
                        element={
                            <RequirePermission
                                permission={[
                                    "ACCOUNT_CLASSIFICATION_VIEW",
                                    "ACCOUNT_CLASSIFICATION_MANAGE",
                                ]}
                            >
                                <AccountingAccountsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/accounting-movements"
                        element={
                            <RequirePermission permission="ACCOUNTING_MOVEMENT_VIEW">
                                <AccountingMovementsPage />
                            </RequirePermission>
                        }
                    />

                    <Route path="/companies" element={<CompaniesPage />} />

                    <Route
                        path="/inventory/products"
                        element={
                            <RequirePermission permission={["INVENTORY_VIEW", "INVENTORY_MANAGE"]}>
                                <InventoryProductsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/inventory/movements"
                        element={
                            <RequirePermission permission={["INVENTORY_VIEW", "INVENTORY_MANAGE"]}>
                                <InventoryKardexPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/assets"
                        element={
                            <RequirePermission permission={["ASSET_VIEW", "ASSET_MANAGE"]}>
                                <AssetsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/people/employees"
                        element={
                            <RequirePermission permission={["EMPLOYEE_VIEW", "EMPLOYEE_MANAGE"]}>
                                <EmployeesPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/people/job-positions"
                        element={
                            <RequirePermission permission={["EMPLOYEE_VIEW", "EMPLOYEE_MANAGE"]}>
                                <JobPositionsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/planning/meetings"
                        element={
                            <RequirePermission
                                permission={["PLANNING_VIEW", "PLANNING_MANAGE"]}
                            >
                                <PlanningMeetingsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/planning/goals"
                        element={
                            <RequirePermission
                                permission={["PLANNING_VIEW", "PLANNING_MANAGE"]}
                            >
                                <PlanningGoalsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/planning/actions"
                        element={
                            <RequirePermission
                                permission={["PLANNING_VIEW", "PLANNING_MANAGE"]}
                            >
                                <PlanningActionsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/sales/pipeline"
                        element={
                            <RequirePermission permission={["CRM_VIEW", "CRM_MANAGE"]}>
                                <SalesPipelinePage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/sales/activities"
                        element={
                            <RequirePermission permission={["CRM_VIEW", "CRM_MANAGE"]}>
                                <SalesActivitiesPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/sales/portfolio"
                        element={
                            <RequirePermission permission={["CRM_VIEW", "CRM_MANAGE"]}>
                                <SalesPortfolioPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/sales/indicators"
                        element={
                            <RequirePermission permission={["CRM_VIEW", "CRM_MANAGE"]}>
                                <SalesIndicatorsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/debts/overview"
                        element={
                            <RequirePermission permission={["DEBT_VIEW", "DEBT_MANAGE"]}>
                                <DebtPortfolioOverviewPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/debts/schedule"
                        element={
                            <RequirePermission permission={["DEBT_VIEW", "DEBT_MANAGE"]}>
                                <DebtPortfolioSchedulePage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/debts/banks"
                        element={
                            <RequirePermission permission={["DEBT_VIEW", "DEBT_MANAGE"]}>
                                <DebtOriginPage origin="BANK" />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/debts/suppliers"
                        element={
                            <RequirePermission permission={["DEBT_VIEW", "DEBT_MANAGE"]}>
                                <DebtOriginPage origin="SUPPLIER" />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/debts/taxes"
                        element={
                            <RequirePermission permission={["DEBT_VIEW", "DEBT_MANAGE"]}>
                                <DebtOriginPage origin="TAX" />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/debts/third-parties"
                        element={
                            <RequirePermission permission={["DEBT_VIEW", "DEBT_MANAGE"]}>
                                <DebtOriginPage origin="THIRD_PARTY" />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/contracts"
                        element={
                            <RequirePermission
                                permission={["CONTRACT_VIEW", "CONTRACT_MANAGE"]}
                            >
                                <ContractsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/clients/monthly-billing"
                        element={
                            <RequirePermission
                                permission={["CONTRACT_VIEW", "CONTRACT_MANAGE"]}
                            >
                                <MonthlyContractBillingPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/clients/service-invoices"
                        element={
                            <RequirePermission
                                permission={["BILLING_VIEW", "BILLING_MANAGE"]}
                            >
                                <ServiceInvoicesPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/dre"
                        element={
                            <RequirePermission permission="DRE_VIEW">
                                <DrePage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/business-partners"
                        element={
                            <RequirePermission
                                permission={BUSINESS_PARTNER_READ_PERMISSIONS}
                            >
                                <BusinessPartnersPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/financial-categories"
                        element={
                            <RequirePermission
                                permission={FINANCIAL_CATEGORY_READ_PERMISSIONS}
                            >
                                <FinancialCategoriesPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/cash-flow/transfers"
                        element={
                            <RequirePermission
                                permission={[
                                    "BANK_ACCOUNT_VIEW",
                                    "BANK_ACCOUNT_MANAGE",
                                ]}
                            >
                                <BankTransfersPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/bank-accounts"
                        element={
                            <RequirePermission
                                permission={[
                                    "BANK_ACCOUNT_VIEW",
                                    "BANK_ACCOUNT_MANAGE",
                                ]}
                            >
                                <BankAccountsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/financial-entries"
                        element={
                            <RequirePermission
                                permission={FINANCIAL_ENTRY_READ_PERMISSIONS}
                            >
                                <FinancialEntriesPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/statements"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <StatementsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/clients/delinquency"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <OpenTitlesPage direction="INCOME" />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/clients/receipts-by-method"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <ReceivedPaymentsByMethodPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/cash-vs-dre"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <CashVsOperationalDrePage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/balance"
                        element={
                            <RequirePermission permission="BALANCE_SHEET_VIEW">
                                <ManagerialBalanceSheetPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/financial-indicators"
                        element={
                            <RequirePermissionGroups
                                groups={[
                                    ["BALANCE_SHEET_VIEW"],
                                    ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
                                ]}
                            >
                                <FinancialIndicatorsPage />
                            </RequirePermissionGroups>
                        }
                    />

                    <Route
                        path="/reports/balance/adjustments"
                        element={
                            <RequirePermission
                                permission={["BALANCE_SHEET_VIEW", "FINANCIAL_ENTRY_MANAGE"]}
                            >
                                <ManagerialBalanceAdjustmentsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/working-capital"
                        element={
                            <RequirePermissionGroups
                                groups={[
                                    ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
                                    ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
                                ]}
                            >
                                <WorkingCapitalPage />
                            </RequirePermissionGroups>
                        }
                    />

                    <Route
                        path="/reports/working-capital-cycle"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <WorkingCapitalCyclePage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/consistency"
                        element={
                            <RequirePermission
                                permission={[
                                    "CONTRACT_VIEW",
                                    "CONTRACT_MANAGE",
                                    "BILLING_VIEW",
                                    "BILLING_MANAGE",
                                    "DEBT_VIEW",
                                    "DEBT_MANAGE",
                                    "INVENTORY_VIEW",
                                    "INVENTORY_MANAGE",
                                ]}
                            >
                                <ConsistencyDiagnosticsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/dre"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <OperationalDrePage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/presentation"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <PresentationResultsPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/receivables"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <OpenTitlesPage
                                    key="INCOME"
                                    direction="INCOME"
                                />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/reports/payables"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <OpenTitlesPage
                                    key="EXPENSE"
                                    direction="EXPENSE"
                                />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/cash-flow/schedule"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <CashFlowSchedulePage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/cash-flow/accounts"
                        element={
                            <RequirePermissionGroups
                                groups={[
                                    ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
                                    ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
                                ]}
                            >
                                <AccountBalancesPage />
                            </RequirePermissionGroups>
                        }
                    />

                    <Route
                        path="/cash-flow/monthly"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <MonthlyCashFlowPage />
                            </RequirePermission>
                        }
                    />

                    <Route
                        path="/cash-flow/daily"
                        element={
                            <RequirePermission
                                permission={[
                                    "FINANCIAL_ENTRY_VIEW",
                                    "FINANCIAL_ENTRY_MANAGE",
                                ]}
                            >
                                <DailyCashFlowPage />
                            </RequirePermission>
                        }
                    />
                </Route>

                {/* Área da Contabilidade: mesmo login, shell do protótipo contábil. */}
                <Route
                    path={`${ACCOUNTING_AREA_BASE_PATH}/*`}
                    element={<RequireAccountingArea />}
                />
            </Route>

            <Route
                path="*"
                element={<Navigate to="/" replace />}
            />
        </Routes>
    )
}
