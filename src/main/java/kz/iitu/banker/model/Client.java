package kz.iitu.banker.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Клиент банка за окошком. Все параметры собираются генератором из справочников и согласованных формул.
 * Активная заявка хранится в таблицах client/txn; после решения снимок уходит в архив application,
 * а временная строка и выписка удаляются.
 */
public class Client {
    private long id;
    private String fullName;
    private boolean female;
    private int age;
    private String birthDate;
    private String profession;
    private String employer;
    private String financialState;
    private String reason;
    private String lifeSituation;
    private long monthlyIncome;
    private long balance;
    private ProductType product = ProductType.CREDIT;
    private long amount;
    private int termMonths;
    private boolean vip;
    private int avatarSeed;
    private int overdueCount;
    private int casinoCount;
    /** Ежемесячный платёж по уже существующему кредиту (виден в выписке); 0, если долгов нет. */
    private long existingDebtPayment;
    /** Скрытая правда о клиенте: игроку не показывается, заполняется генератором. */
    private ClientTruth truth;
    private final Inspection inspection = new Inspection();

    public Inspection inspection() { return inspection; }

    // документы
    private long certIncome;
    private String certEmployer;
    private String idName;
    private String idBirthDate;
    private String idNumber;
    private LocalDate idExpiry;
    private final List<Transaction> statement = new ArrayList<>();

    // ---- вычисляемые значения ----

    public long monthlyPayment() {
        return product.payment(amount, termMonths);
    }

    /** Средний ежемесячный приход по выписке (только зарплатные поступления). */
    public long avgMonthlyIncome() {
        long sum = 0;
        int n = 0;
        for (Transaction t : statement) {
            if (t.kind() == TxKind.SALARY) {
                sum += t.amount();
                n++;
            }
        }
        return n == 0 ? 0 : sum / 6;
    }

    public int penaltyCount() { return count(TxKind.PENALTY); }

    public int suspiciousCount() { return count(TxKind.SUSPICIOUS); }

    private int count(TxKind kind) {
        int n = 0;
        for (Transaction t : statement) if (t.kind() == kind) n++;
        return n;
    }

    // ---- геттеры / сеттеры ----

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public boolean isFemale() { return female; }
    public void setFemale(boolean female) { this.female = female; }
    public int getAge() { return age; }
    public void setAge(int age) { this.age = age; }
    public String getBirthDate() { return birthDate; }
    public void setBirthDate(String birthDate) { this.birthDate = birthDate; }
    public String getProfession() { return profession; }
    public void setProfession(String profession) { this.profession = profession; }
    public String getEmployer() { return employer; }
    public void setEmployer(String employer) { this.employer = employer; }
    public String getFinancialState() { return financialState; }
    public void setFinancialState(String financialState) { this.financialState = financialState; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getLifeSituation() { return lifeSituation; }
    public void setLifeSituation(String lifeSituation) { this.lifeSituation = lifeSituation; }
    public long getMonthlyIncome() { return monthlyIncome; }
    public void setMonthlyIncome(long monthlyIncome) { this.monthlyIncome = monthlyIncome; }
    public long getBalance() { return balance; }
    public void setBalance(long balance) { this.balance = balance; }
    public ProductType getProduct() { return product; }
    public void setProduct(ProductType product) { this.product = product; }
    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = amount; }
    public int getTermMonths() { return termMonths; }
    public void setTermMonths(int termMonths) { this.termMonths = termMonths; }
    public boolean isVip() { return vip; }
    public void setVip(boolean vip) { this.vip = vip; }
    public int getAvatarSeed() { return avatarSeed; }
    public void setAvatarSeed(int avatarSeed) { this.avatarSeed = avatarSeed; }
    public int getOverdueCount() { return overdueCount; }
    public void setOverdueCount(int overdueCount) { this.overdueCount = overdueCount; }
    public int getCasinoCount() { return casinoCount; }
    public void setCasinoCount(int casinoCount) { this.casinoCount = casinoCount; }
    public long getExistingDebtPayment() { return existingDebtPayment; }
    public void setExistingDebtPayment(long existingDebtPayment) { this.existingDebtPayment = existingDebtPayment; }
    public ClientTruth getTruth() { return truth; }
    public void setTruth(ClientTruth truth) { this.truth = truth; }
    public long getCertIncome() { return certIncome; }
    public void setCertIncome(long certIncome) { this.certIncome = certIncome; }
    public String getCertEmployer() { return certEmployer; }
    public void setCertEmployer(String certEmployer) { this.certEmployer = certEmployer; }
    public String getIdName() { return idName; }
    public void setIdName(String idName) { this.idName = idName; }
    public String getIdBirthDate() { return idBirthDate; }
    public void setIdBirthDate(String idBirthDate) { this.idBirthDate = idBirthDate; }
    public String getIdNumber() { return idNumber; }
    public void setIdNumber(String idNumber) { this.idNumber = idNumber; }
    public LocalDate getIdExpiry() { return idExpiry; }
    public void setIdExpiry(LocalDate idExpiry) { this.idExpiry = idExpiry; }
    public List<Transaction> getStatement() { return statement; }
}
