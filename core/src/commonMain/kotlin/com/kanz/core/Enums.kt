package com.kanz.core

import kotlinx.serialization.Serializable

@Serializable enum class AccountKind { MAIN, FAMILY, GOAL, SYSTEM_FUNDING, SYSTEM_OUTSIDE }
@Serializable enum class TxKind { ADD_MONEY, TRANSFER, BILL, TOP_UP, FINE, DOCUMENT, PURCHASE, ABROAD, GOAL_IN, GOAL_OUT }
@Serializable enum class Category { INCOME, TRANSFER, SAVING, GROCERIES, BILLS, EATING_OUT, TRANSPORT, SHOPPING, GOVERNMENT, EDUCATION, RENT, DONATION, TOP_UP, OTHER;
    /** Categories a person can budget for or pick for a purchase. */
    val isSpending get() = this != INCOME && this != TRANSFER && this != SAVING
}
@Serializable enum class Direction { ALL, OUT, IN }
@Serializable enum class CardColor { POMEGRANATE, PALM, SAFFRON }
@Serializable enum class CardStatus { ACTIVE, FROZEN, LOST;
    /** Lost is final: a lost card can never be used again. */
    fun canBecome(next: CardStatus) = this != LOST && this != next
}
@Serializable enum class PurchaseChannel { ONLINE, CONTACTLESS, ABROAD, CASH_MACHINE }
@Serializable enum class BillerKind { ELECTRICITY, WATER, INTERNET, MOBILE, EDUCATION, RENT, DONATION, OTHER;
    val category get() = when (this) {
        EDUCATION -> Category.EDUCATION
        RENT -> Category.RENT
        DONATION -> Category.DONATION
        else -> Category.BILLS
    }
}
@Serializable enum class DocumentKind { PASSPORT, NATIONAL_ID, VISA, DRIVING_LICENCE, VEHICLE_REGISTRATION, MUNICIPALITY, COURT }
@Serializable enum class FineKind { SPEEDING, PARKING, LANE_CHANGE, RED_LIGHT, OTHER }
@Serializable enum class GoalPhoto { TRIP, LAPTOP, EMERGENCY, HOME, NONE }
@Serializable enum class FamilyRole { OWNER, FULL, VIEW }
@Serializable enum class RequestStatus { PENDING, PAID, DECLINED, CANCELLED }
@Serializable enum class NoticeKind { BILL_DUE, BILL_PAID, BILL_FAILED, BUDGET_OVER, MONEY_IN, GOAL_PROGRESS, GOAL_REACHED, DOCUMENT_EXPIRING, NEW_SIGN_IN, REQUEST_IN, REQUEST_PAID, CARD_READY, FAMILY_ADDED, PASSWORD_CHANGED, SAVING_FAILED, TOP_UP_FAILED, TOP_UP_DONE }
@Serializable enum class NoticeGroup { MONEY, BILLS, PLANNING, SECURITY }
val NoticeKind.group get() = when (this) {
    NoticeKind.MONEY_IN, NoticeKind.REQUEST_IN, NoticeKind.REQUEST_PAID, NoticeKind.FAMILY_ADDED -> NoticeGroup.MONEY
    NoticeKind.BILL_DUE, NoticeKind.BILL_PAID, NoticeKind.BILL_FAILED, NoticeKind.DOCUMENT_EXPIRING, NoticeKind.TOP_UP_FAILED, NoticeKind.TOP_UP_DONE -> NoticeGroup.BILLS
    NoticeKind.BUDGET_OVER, NoticeKind.GOAL_PROGRESS, NoticeKind.GOAL_REACHED, NoticeKind.SAVING_FAILED -> NoticeGroup.PLANNING
    NoticeKind.NEW_SIGN_IN, NoticeKind.CARD_READY, NoticeKind.PASSWORD_CHANGED -> NoticeGroup.SECURITY
}

/** Stable codes. The app translates by code and never shows the server's message. */
@Serializable enum class ErrorCode {
    VALIDATION, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, CONFLICT, RATE_LIMITED, INTERNAL,
    BAD_CREDENTIALS, EMAIL_NOT_VERIFIED, SIGN_UP_CLOSED, CODE_WRONG, CODE_EXPIRED, CODE_TOO_MANY_TRIES, EMAIL_NOT_SENT,
    PASSWORD_WEAK, DEMO_NOT_ALLOWED, PIN_NOT_SET, PIN_WRONG, PIN_LOCKED, PIN_WEAK, BIOMETRIC_REJECTED, APPROVAL_NEEDED,
    INSUFFICIENT_FUNDS, SAME_ACCOUNT, AMOUNT_INVALID, ALREADY_PAID, IDEMPOTENCY_REUSED,
    CARD_FROZEN, CARD_LOST, CARD_LIMIT_DAILY, CARD_LIMIT_CASH, CARD_LIMIT_MONTHLY, CARD_USE_OFF,
    RATE_TOO_OLD, RATE_MISSING, USER_NOT_FOUND, FAMILY_EXISTS, READ_ONLY, GOAL_NOT_EMPTY,
}
