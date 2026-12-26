package com.lizard.errorpicker.ui.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lizard.errorpicker.App
import com.lizard.errorpicker.ui.AppViewModel
import com.lizard.errorpicker.ui.camera.CameraScreen
import com.lizard.errorpicker.ui.confirm.ConfirmScreen
import com.lizard.errorpicker.ui.confirm.ConfirmViewModel
import com.lizard.errorpicker.ui.home.HomeScreen
import com.lizard.errorpicker.ui.knowledge.KnowledgeDetailScreen
import com.lizard.errorpicker.ui.knowledge.KnowledgeScreen
import com.lizard.errorpicker.ui.onboarding.OnboardingScreen
import com.lizard.errorpicker.ui.practice.PracticeScreen
import com.lizard.errorpicker.ui.practice.PracticeSessionScreen
import com.lizard.errorpicker.ui.profile.ProfileScreen
import com.lizard.errorpicker.ui.questions.QuestionDetailScreen
import com.lizard.errorpicker.ui.questions.QuestionsScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val CAMERA = "camera"
    const val CONFIRM = "confirm/{draftId}"
    const val RECROP = "recrop/{questionId}"
    const val QUESTIONS = "questions"
    const val QUESTION_DETAIL = "questions/{questionId}"
    const val PRACTICE = "practice"
    const val PRACTICE_SESSION = "practice/{setId}"
    const val KNOWLEDGE = "knowledge"
    const val KNOWLEDGE_DETAIL = "knowledge/{cardId}"
    const val PROFILE = "profile"

    fun confirm(draftId: String) = "confirm/$draftId"
    fun recrop(questionId: String) = "recrop/$questionId"
    fun questionDetail(id: String) = "questions/$id"
    fun practiceSession(setId: String) = "practice/$setId"
    fun knowledgeDetail(id: String) = "knowledge/$id"
}

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val appVm: AppViewModel = viewModel()
    val nav = rememberNavController()
    val backEntry by nav.currentBackStackEntryAsState()
    val route = backEntry?.destination?.route

    val start = remember { if (app.prefs.onboardingDone) Routes.HOME else Routes.ONBOARDING }
    val topRoutes = setOf(Routes.HOME, Routes.CAMERA, Routes.QUESTIONS, Routes.PRACTICE, Routes.KNOWLEDGE)
    val showBottom = route in topRoutes

    Scaffold(
        bottomBar = { if (showBottom && route != null) LizardBottomBar(route, nav) }
    ) { padding ->
        NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(onDone = {
                    app.prefs.onboardingDone = true
                    nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                })
            }
            composable(Routes.HOME) {
                HomeScreen(
                    appVm = appVm,
                    onGoCamera = { nav.navigate(Routes.CAMERA) },
                    onGoQuestions = { nav.navigate(Routes.QUESTIONS) },
                    onManageChildren = { nav.navigate(Routes.PROFILE) },
                    onOpenQuestion = { nav.navigate(Routes.questionDetail(it)) }
                )
            }
            composable(Routes.CAMERA) {
                CameraScreen(
                    appVm = appVm,
                    onBack = { nav.popBackStack() },
                    onRecognized = { draftId -> nav.navigate(Routes.confirm(draftId)) }
                )
            }
            composable(
                Routes.CONFIRM,
                arguments = listOf(navArgument("draftId") { type = NavType.StringType })
            ) { entry ->
                val draftId = entry.arguments?.getString("draftId")
                val child by appVm.currentChild.collectAsStateWithLifecycle()
                val vm: ConfirmViewModel = viewModel()
                ConfirmScreen(
                    vm = vm,
                    childId = child?.childId ?: "",
                    draftId = draftId,
                    onBack = { nav.popBackStack() },
                    onSaved = { nav.navigate(Routes.QUESTIONS) { popUpTo(Routes.HOME); launchSingleTop = true } },
                    onOpenQuestions = { nav.navigate(Routes.QUESTIONS) { popUpTo(Routes.HOME); launchSingleTop = true } },
                    onLassoHintConsumed = {}
                )
            }
            composable(
                Routes.RECROP,
                arguments = listOf(navArgument("questionId") { type = NavType.StringType })
            ) { entry ->
                val qid = entry.arguments?.getString("questionId")
                val child by appVm.currentChild.collectAsStateWithLifecycle()
                val vm: ConfirmViewModel = viewModel()
                ConfirmScreen(
                    vm = vm,
                    childId = child?.childId ?: "",
                    draftId = null,
                    recropQuestionId = qid,
                    onBack = { nav.popBackStack() },
                    onSaved = { nav.popBackStack() },
                    onOpenQuestions = { nav.popBackStack() },
                    onLassoHintConsumed = {}
                )
            }
            composable(Routes.QUESTIONS) {
                QuestionsScreen(
                    appVm = appVm,
                    onOpenDetail = { nav.navigate(Routes.questionDetail(it)) },
                    onGoCamera = { nav.navigate(Routes.CAMERA) },
                    onOpenProfile = { nav.navigate(Routes.PROFILE) }
                )
            }
            composable(
                Routes.QUESTION_DETAIL,
                arguments = listOf(navArgument("questionId") { type = NavType.StringType })
            ) { entry ->
                val qid = entry.arguments?.getString("questionId") ?: return@composable
                QuestionDetailScreen(
                    questionId = qid,
                    onBack = { nav.popBackStack() },
                    onRecrop = { nav.navigate(Routes.recrop(it)) },
                    onGoPractice = { nav.navigate(Routes.PRACTICE) },
                    onGoKnowledge = { nav.navigate(Routes.KNOWLEDGE) }
                )
            }
            composable(Routes.PRACTICE) {
                PracticeScreen(
                    appVm = appVm,
                    onOpenSet = { nav.navigate(Routes.practiceSession(it)) },
                    onGoCamera = { nav.navigate(Routes.CAMERA) },
                    onOpenProfile = { nav.navigate(Routes.PROFILE) }
                )
            }
            composable(
                Routes.PRACTICE_SESSION,
                arguments = listOf(navArgument("setId") { type = NavType.StringType })
            ) { entry ->
                val setId = entry.arguments?.getString("setId") ?: return@composable
                val child by appVm.currentChild.collectAsStateWithLifecycle()
                PracticeSessionScreen(setId = setId, childId = child?.childId ?: "", onBack = { nav.popBackStack() })
            }
            composable(Routes.KNOWLEDGE) {
                KnowledgeScreen(
                    appVm = appVm,
                    onOpenCard = { nav.navigate(Routes.knowledgeDetail(it)) },
                    onOpenProfile = { nav.navigate(Routes.PROFILE) }
                )
            }
            composable(
                Routes.KNOWLEDGE_DETAIL,
                arguments = listOf(navArgument("cardId") { type = NavType.StringType })
            ) { entry ->
                val cardId = entry.arguments?.getString("cardId") ?: return@composable
                val child by appVm.currentChild.collectAsStateWithLifecycle()
                KnowledgeDetailScreen(
                    cardId = cardId,
                    childId = child?.childId ?: "",
                    onBack = { nav.popBackStack() },
                    onGoPractice = { nav.navigate(Routes.PRACTICE) }
                )
            }
            composable(Routes.PROFILE) {
                ProfileScreen(appVm = appVm, onBack = { nav.popBackStack() })
            }
        }
    }
}

@Composable
private fun LizardBottomBar(route: String, nav: androidx.navigation.NavHostController) {
    val items = listOf(
        BottomItem(Routes.HOME, "首页", Icons.Filled.Home),
        BottomItem(Routes.CAMERA, "拍照", Icons.Filled.PhotoCamera),
        BottomItem(Routes.QUESTIONS, "错题", Icons.Filled.MenuBook),
        BottomItem(Routes.PRACTICE, "练习", Icons.Filled.Edit),
        BottomItem(Routes.KNOWLEDGE, "讲解", Icons.Filled.Lightbulb)
    )
    NavigationBar {
        items.forEach { item ->
            NavigationBarItem(
                selected = route == item.route,
                onClick = {
                    nav.navigate(item.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label) }
            )
        }
    }
}
