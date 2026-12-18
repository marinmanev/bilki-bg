package bg.herbs.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun dataLoadsAndLinksResolve() {
        assertEquals(49, Repo.herbs.size)
        assertTrue(Repo.poisons.size >= 20)
        Repo.all.forEach { p ->
            p.lookalikes.forEach { assertNotNull("${p.id} -> $it", Repo.plant(it)) }
            p.regions.forEach { assertNotNull("${p.id} -> $it", Repo.region(it)) }
        }
    }

    @Test fun matchingFlagsPoisons() {
        val c = PlantNet.matchLocal("Colchicum autumnale", emptyList(), "Colchicaceae", 0.8)
        assertEquals("mrazovets", c.match?.id)
        val t = PlantNet.matchLocal("Thymus serpyllum", emptyList(), "Lamiaceae", 0.6)
        assertEquals("mashterka", t.match?.id)
        val a = PlantNet.matchLocal("Aconitum napellus", emptyList(), "Ranunculaceae", 0.6)
        assertEquals("samakitka", a.match?.id)
        val h = PlantNet.matchLocal("Hypericum maculatum", emptyList(), "Hypericaceae", 0.5)
        assertNull(h.match); assertEquals("kantarion", h.genusMatches.first().id)
    }

    @Test fun navigatesAllScreens() {
        rule.onNodeWithText("Билките на България").assertExists()
        rule.onNodeWithText("Търси билка (име, латинско, народно)").performTextInput("мечи")
        rule.onNodeWithText("Мечи лук").performClick()
        rule.onNodeWithText("☠️ Опасни двойници – сравнете!").performScrollTo().assertExists()
        rule.onNodeWithText("Есенен мразовец").performScrollTo().performClick()
        rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("☠️ СМЪРТНО ОТРОВНО")); rule.onNodeWithText("☠️ СМЪРТНО ОТРОВНО").assertExists()

        rule.onAllNodesWithText("Отровни")[0].performClick()
        rule.onNodeWithText("Първа помощ").performClick()
        rule.onNodeWithText("Токсикология").assertExists()
        rule.onNodeWithText("Как да ги познаем").performClick()
        rule.onNodeWithText("🛑  Златното правило").assertExists()

        rule.onAllNodesWithText("Камера")[0].performClick()
        rule.onNodeWithText("Снимай").assertExists()
        rule.onNodeWithText("🔎 Определяне по признаци (без интернет)").performScrollTo().performClick()
        rule.onNodeWithText("жълт").performClick()
        rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Жълт кантарион")); rule.onNodeWithText("Жълт кантарион").assertExists()

        rule.onAllNodesWithText("Бране")[0].performClick()
        rule.onNodeWithText("📅 Календар на брането").performClick()
        rule.onNodeWithText("Юли").performClick()
        rule.onNodeWithText("Юли", substring = true).assertExists()

        rule.onAllNodesWithText("Райони")[0].performClick()
        rule.onNodeWithText("Пирин").performClick()
        rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Мурсалски чай")); rule.onNodeWithText("Мурсалски чай").assertExists()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeminiParseTest {
    @Test fun parsesFencedJsonAndMatches() {
        androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().let { Repo.load(it) }
        val raw = "```json\n{\"not_plant\":false,\"name_bg\":\"Есенен мразовец\",\"latin\":\"Colchicum autumnale\",\"confidence\":82,\"toxicity\":\"смъртно отровно\",\"features\":\"x\",\"lookalikes\":\"мечи лук\",\"advice\":\"не берете\",\"alternatives\":[{\"name_bg\":\"Мечи лук\",\"latin\":\"Allium ursinum\"}]}\n```"
        val r = Gemini.parse(raw, "m")
        assertEquals(82, r.confidence)
        assertEquals("mrazovets", r.local?.id)
        assertEquals("Allium ursinum", r.alternatives.first().second)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotosTest {
    @Test fun everyPlantHasBundledPhoto() {
        Repo.load(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val missing = Repo.all.filter { Repo.credits[it.id] == null }.map { it.id }
        assertTrue("missing: $missing", missing.isEmpty())
        Repo.credits.values.forEach { assertTrue(it.license.isNotBlank()) }
    }
}
