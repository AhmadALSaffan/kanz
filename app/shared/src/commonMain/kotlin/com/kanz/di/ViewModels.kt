package com.kanz.di

import com.kanz.AppViewModel
import com.kanz.feature.abroad.*
import com.kanz.feature.auth.*
import com.kanz.feature.bills.*
import com.kanz.feature.cards.*
import com.kanz.feature.common.Approver
import com.kanz.feature.family.FamilyViewModel
import com.kanz.feature.government.*
import com.kanz.feature.home.*
import com.kanz.feature.notices.*
import com.kanz.feature.planning.*
import com.kanz.feature.profile.*
import com.kanz.feature.scan.ScanViewModel
import com.kanz.feature.transfers.*
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val viewModelModule = module {
    singleOf(::Approver)
    viewModelOf(::AppViewModel); viewModelOf(::AuthViewModel); viewModelOf(::CreatePinViewModel); viewModelOf(::ReadyViewModel); viewModelOf(::UnlockViewModel)
    viewModelOf(::HomeViewModel); viewModelOf(::FamilyViewModel)
    viewModel { p -> AddMoneyViewModel(p.getOrNull(), get()) }
    viewModel { p -> ActivityViewModel(p.get(), get(), get()) }
    viewModelOf(::SendViewModel); viewModelOf(::NewRecipientViewModel); viewModelOf(::SplitViewModel); viewModelOf(::RequestsViewModel); viewModelOf(::ScanViewModel)
    viewModel { p -> AmountViewModel(p[0], p[1], get(), get()) }
    viewModel { p -> ReviewViewModel(p.get(), get(), get(), get()) }
    viewModelOf(::AbroadViewModel); viewModelOf(::NewAbroadViewModel)
    viewModel { p -> AbroadReviewViewModel(p.get(), get(), get()) }
    viewModelOf(::CardsViewModel); viewModelOf(::NewCardViewModel)
    viewModel { p -> LimitsViewModel(p.get(), get()) }
    viewModel { p -> PurchaseViewModel(p.get(), get(), get()) }
    viewModelOf(::PaymentsViewModel); viewModelOf(::TopUpViewModel)
    viewModel { p -> BillsViewModel(p[0], p[1], get(), get(), get()) }
    viewModel { p -> BillerViewModel(p.get(), get(), get(), get()) }
    viewModel { p -> NewBillerViewModel(p.getOrNull(), get()) }
    viewModelOf(::GovernmentViewModel); viewModelOf(::FinesViewModel); viewModelOf(::NewFineViewModel)
    viewModel { p -> RenewalViewModel(p.get(), get(), get()) }
    viewModel { p -> NewDocumentViewModel(p.getOrNull(), get(), get()) }
    viewModelOf(::InsightsViewModel); viewModelOf(::BudgetsViewModel); viewModelOf(::GoalsViewModel)
    viewModel { p -> EditBudgetViewModel(p.getOrNull(), get()) }
    viewModel { p -> GoalViewModel(p.get(), get()) }
    viewModel { p -> EditGoalViewModel(p.getOrNull(), get()) }
    viewModel { p -> MoveGoalViewModel(p[0], p[1], get(), get()) }
    viewModelOf(::NoticesViewModel); viewModelOf(::NoticeSettingsViewModel)
    viewModelOf(::ProfileViewModel); viewModelOf(::DetailsViewModel); viewModelOf(::SecurityViewModel); viewModelOf(::ChangePinViewModel); viewModelOf(::PasswordViewModel)
}
