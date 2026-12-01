package com.finemp.accounting.classification;

import com.finemp.accounting.account.AccountingAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.util.UUID;

@Entity
@Table(name = "accounting_account_classifications")
public class AccountingAccountClassification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "accounting_account_id", nullable = false, unique = true)
    private AccountingAccount accountingAccount;

    @Column(name = "dre_classification")
    private String dreClassification;

    @Column(name = "dre_open_classification")
    private String dreOpenClassification;

    @Column(name = "ebitda_classification")
    private String ebitdaClassification;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dre_classification_id")
    private DreClassification classification;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected AccountingAccountClassification() {
    }

    public AccountingAccountClassification(
            AccountingAccount accountingAccount,
            String dreClassification,
            String dreOpenClassification,
            String ebitdaClassification) {
        this.accountingAccount = accountingAccount;
        this.dreClassification = dreClassification;
        this.dreOpenClassification = dreOpenClassification;
        this.ebitdaClassification = ebitdaClassification;
    }

    public AccountingAccountClassification(
            AccountingAccount accountingAccount,
            DreClassification classification) {

        this.accountingAccount = accountingAccount;
        this.classification = classification;
        this.dreClassification = classification.getDreClassification();
        this.dreOpenClassification = classification.getDreOpenClassification();
        this.ebitdaClassification = classification.getEbitdaClassification();
    }

    public UUID getId() {
        return id;
    }

    public AccountingAccount getAccountingAccount() {
        return accountingAccount;
    }

    public String getDreClassification() {
        return dreClassification;
    }

    public String getDreOpenClassification() {
        return dreOpenClassification;
    }

    public String getEbitdaClassification() {
        return ebitdaClassification;
    }

    public DreClassification getClassification() {
        return classification;
    }

    public long getVersion() {
        return version;
    }

    public void reclassify(DreClassification classification) {
        this.classification = classification;

        this.dreClassification = classification.getDreClassification();
        this.dreOpenClassification = classification.getDreOpenClassification();
        this.ebitdaClassification = classification.getEbitdaClassification();
    }
}