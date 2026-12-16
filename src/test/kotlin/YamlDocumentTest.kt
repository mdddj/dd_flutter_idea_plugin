import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jetbrains.yaml.psi.YAMLFile
import org.jetbrains.yaml.psi.impl.YAMLKeyValueImpl
import shop.itbug.flutterx.document.YamlDocument
import shop.itbug.flutterx.model.Latest
import shop.itbug.flutterx.model.PubVersionDataModel
import shop.itbug.flutterx.model.Pubspec
import shop.itbug.flutterx.util.DartVersionType
import shop.itbug.flutterx.util.YamlExtends
import shop.itbug.flutterx.util.versionType

class YamlDocumentTest : BasePlatformTestCase() {
    fun testAnyDependencyProvidesPackageModel() {
        val file = configurePubspec()
        val dependency = findKeyValue(file, PACKAGE_NAME)
        val yamlExtends = YamlExtends(dependency)

        val versionName = yamlExtends.getDartPluginNameAndVersion()
        val packageModel = yamlExtends.getMyDartPackageModel()

        assertEquals(PACKAGE_NAME, versionName?.name)
        assertEquals("any", versionName?.version)
        assertEquals(DartVersionType.Any, packageModel?.detail?.versionType)
    }

    fun testAnyDependencyResolvesHoverOnKeyAndValue() {
        val file = configurePubspec()
        val dependency = findKeyValue(file, PACKAGE_NAME)
        val keyLeaf = dependency.key?.let { PsiTreeUtil.getDeepestFirst(it) }
        val valueLeaf = dependency.value?.let { PsiTreeUtil.getDeepestFirst(it) }
        val document = YamlDocument()

        assertSame(
            dependency,
            document.getCustomDocumentationElement(
                myFixture.editor,
                file,
                keyLeaf,
                keyLeaf!!.textRange.startOffset,
            ),
        )
        assertSame(
            dependency,
            document.getCustomDocumentationElement(
                myFixture.editor,
                file,
                valueLeaf,
                valueLeaf!!.textRange.startOffset,
            ),
        )
        assertSame(
            dependency,
            document.getCustomDocumentationElement(
                myFixture.editor,
                file,
                null,
                valueLeaf.textRange.startOffset,
            ),
        )
    }

    fun testAnyDependencyGeneratesPluginDetail() {
        val file = configurePubspec()
        val dependency = findKeyValue(file, PACKAGE_NAME)
        val valueLeaf = dependency.value?.let { PsiTreeUtil.getDeepestFirst(it) }
        val requestedPackages = mutableListOf<String>()
        val details = createPubVersionData()
        val document = YamlDocument { packageName ->
            requestedPackages += packageName
            details
        }

        val html = document.generateDoc(valueLeaf, valueLeaf)

        assertEquals(listOf(PACKAGE_NAME), requestedPackages)
        assertTrue(html.contains("Plugin detail"))
        assertTrue(html.contains("Test package"))
        assertTrue(html.contains(PACKAGE_NAME))
    }

    private fun configurePubspec(): YAMLFile {
        return myFixture.configureByText(
            "pubspec.yaml",
            """
                name: demo
                environment:
                  sdk: ^3.9.0
                dependencies:
                  network_info_plus: any
            """.trimIndent(),
        ) as YAMLFile
    }

    private fun findKeyValue(file: YAMLFile, key: String): YAMLKeyValueImpl {
        return PsiTreeUtil.findChildrenOfType(file, YAMLKeyValueImpl::class.java)
            .first { it.keyText == key }
    }

    private fun createPubVersionData(): PubVersionDataModel {
        val pubspec = Pubspec(
            name = PACKAGE_NAME,
            version = "7.0.0",
            homepage = null,
            description = "Test package",
            environment = null,
            dependencies = null,
            repository = null,
            devDependencies = null,
        )
        val latest = Latest(
            version = "7.0.0",
            pubspec = pubspec,
            description = "Test package",
            archiveURL = "https://example.test/network_info_plus.zip",
            published = "2026-08-01T00:00:00.000Z",
        )
        return PubVersionDataModel(
            name = PACKAGE_NAME,
            latest = latest,
            versions = emptyList(),
            jsonText = "{}",
            isDiscontinued = false,
        )
    }

    private companion object {
        const val PACKAGE_NAME = "network_info_plus"
    }
}
