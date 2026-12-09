package dev.scottluo.eclipseformatter.format

import com.intellij.ide.highlighter.XmlFileType
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionPlaces
import com.intellij.openapi.actionSystem.ActionUiKind
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.WriteIntentReadAction
import com.intellij.openapi.command.undo.UndoManager
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.project.ProjectManager
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.xml.XmlComment
import com.intellij.psi.xml.XmlFile
import com.intellij.psi.xml.XmlProcessingInstruction
import com.intellij.psi.xml.XmlTag
import com.intellij.testFramework.LightVirtualFile
import com.intellij.testFramework.junit5.RunInEdt
import com.intellij.testFramework.junit5.TestApplication
import org.apache.ibatis.builder.BuilderException
import org.apache.ibatis.builder.xml.XMLMapperBuilder
import org.apache.ibatis.mapping.BoundSql
import org.apache.ibatis.session.Configuration
import org.apache.ibatis.session.defaults.DefaultSqlSessionFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.sql.Connection
import java.sql.DriverManager

@TestApplication
@RunInEdt(allMethods = true)
class MyBatisMapperFormatterTest {
    private val project get() = ProjectManager.getInstance().defaultProject

    @Test
    fun testActionFormatsCurrentDocument() = WriteIntentReadAction.run(Runnable {
        val source = mapper("""<select id="a" resultType="int">SELECT id FROM task</select>""")
        val expected = format(source).xml
        val virtualFile = LightVirtualFile("Mapper.xml", XmlFileType.INSTANCE, source)
        val file = checkNotNull(PsiManager.getInstance(project).findFile(virtualFile))
        val document = checkNotNull(FileDocumentManager.getInstance().getDocument(virtualFile))
        val editorFactory = EditorFactory.getInstance()
        val editor = editorFactory.createEditor(document, project)
        try {
            val action = checkNotNull(ActionManager.getInstance()
                .getAction("io.github.cnscottluo.eclipseformatter.FormatMyBatisMapper"))
            val data = SimpleDataContext.builder()
                .add(CommonDataKeys.EDITOR, editor)
                .add(CommonDataKeys.PSI_FILE, file)
                .add(CommonDataKeys.PROJECT, project)
                .build()
            val event = AnActionEvent.createEvent(
                action, data, null, ActionPlaces.EDITOR_POPUP, ActionUiKind.POPUP, null,
            )
            action.update(event)
            assertTrue(event.presentation.isEnabledAndVisible)
            action.actionPerformed(event)
            assertEquals(expected, document.text)
            val fileEditor = TextEditorProvider.getInstance().getTextEditor(editor)
            val undoManager = UndoManager.getInstance(project)
            assertTrue(undoManager.isUndoAvailable(fileEditor))
            undoManager.undo(fileEditor)
            assertEquals(source, document.text)
            undoManager.redo(fileEditor)
            assertEquals(expected, document.text)
        } finally {
            editorFactory.releaseEditor(editor)
        }
    })

    @Test
    fun testBlankLinesBetweenTopLevelDefinitions() {
        val source = mapper(
            """
            <!-- Result mapping -->

            <resultMap id="mapping" type="map"><result column="ID" property="id"/></resultMap><sql id="columns"> id </sql><!-- End of fragment -->
            <!-- Reads tasks -->

            <!-- Used by the task list -->

            <select id="read" resultType="map">SELECT id FROM task</select>


            <delete id="remove">DELETE FROM task WHERE id = #{id}</delete>
            """,
        )
        val expected = mapper(
            """
            <!-- Result mapping -->
            <resultMap id="mapping" type="map"><result column="ID" property="id"/></resultMap>

            <sql id="columns"> id </sql><!-- End of fragment -->

            <!-- Reads tasks -->
            <!-- Used by the task list -->
            <select id="read" resultType="map">
                SELECT
                    id
                FROM task
            </select>

            <delete id="remove">
                DELETE FROM task
                WHERE id = #{id}
            </delete>
            """,
            leadingBlankLine = true,
        ).replace("\n    \n", "\n\n")

        val result = format(source)
        assertEquals(expected, result.xml)
        assertEquals(result, format(result.xml))
    }

    @Test
    fun testDynamicRosterWithWindowFunctions() {
        val source = mapper(
            """
            <select id="roster" resultType="map">
                SELECT r.id FROM (
                    SELECT ranked.id FROM (
                        <!-- Rank candidates for each interviewer -->
                        SELECT bi.id, MAX(bi.lead) OVER (PARTITION BY bi.id) AS lead,
                        ROW_NUMBER() OVER (PARTITION BY bi.id ORDER BY bi.batch_id DESC) AS rn FROM batch_interviewer bi
                        <if test="batchId != null">
                            JOIN batch b ON b.id = bi.batch_id AND b.id = #{batchId}
                        </if>
                        WHERE bi.deleted = 0
                    ) ranked WHERE ranked.rn = 1
                    <if test="batchId == null">
                        UNION ALL SELECT i.id FROM plan_interviewer i WHERE i.active = 1
                        AND NOT EXISTS (SELECT 1 FROM batch_interviewer bi WHERE bi.id = i.id)
                    </if>
                ) r LEFT JOIN check_in ck ON ck.interviewer_id = r.id
                <where>
                    <if test="keyword != null">
                        AND (r.id = #{keyword}
                        <if test="identification != ''"> OR r.id = #{identification} </if>
                        )
                    </if>
                </where>
                ORDER BY r.id
            </select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("<mapper namespace=\"sample.Mapper\">\n\n    <select"))
        val expectedWindow = """
            |                <!-- Rank candidates for each interviewer -->
            |                SELECT
            |                    bi.id,
            |                    MAX(bi.lead) OVER (PARTITION BY bi.id) AS lead,
            |                    ROW_NUMBER() OVER (
            |                        PARTITION BY bi.id
            |                        ORDER BY bi.batch_id DESC
            |                    ) AS rn
        """.trimMargin()
        assertTrue(result.xml.contains(expectedWindow))
        assertTrue(result.xml.contains("                    JOIN batch b\n                        ON b.id = bi.batch_id\n"))
        assertTrue(result.xml.contains("                UNION ALL\n                SELECT\n                    i.id\n"))
        assertTrue(result.xml.contains("            ON ck.interviewer_id = r.id\n        <where>\n"))
        assertEquals(result, format(result.xml))

        val before = configuration(source)
        val after = configuration(result.xml)
        for (batchId in listOf(null, 7)) {
            for (keyword in listOf(null, "Andrew")) {
                for (identification in listOf("", "0123")) {
                    assertSameSql(before, after, "roster", mapOf(
                        "batchId" to batchId, "keyword" to keyword, "identification" to identification,
                    ))
                }
            }
        }
    }

    @Test
    fun testNestedQueriesAndConditions() {
        val source = mapper(
            """
            <select id="query" resultType="map">
              SELECT t.id AS ID, CASE WHEN EXISTS (SELECT 1 FROM question q JOIN binding b ON q.id = b.id AND b.active = 1 WHERE b.owner = t.id) THEN 1 ELSE 0 END AS FLAG,
                (SELECT COUNT(*) FROM item i WHERE i.owner = t.id AND i.active = 1) AS TOTAL
              FROM task t LEFT JOIN (SELECT i.owner, COUNT(*) AS TOTAL FROM item i GROUP BY i.owner) counts ON counts.owner = t.id AND counts.TOTAL &lt;&gt; 0
              WHERE t.active = 1
              <if test="keyword != null">
                AND (t.name LIKE CONCAT('%', #{keyword}, '%') OR (t.id BETWEEN 1 AND 9 AND NOT (t.a = 1 OR t.b = 2)))
              </if>
              AND t.created <![CDATA[<=]]> #{end}
              ORDER BY CASE WHEN t.sort_no IS NULL THEN 1 ELSE 0 END, t.sort_no, t.id
            </select>
            """,
        )
        val expected = mapper(
            """
            <select id="query" resultType="map">
                SELECT
                    t.id AS ID,
                    CASE
                        WHEN EXISTS (
                            SELECT
                                1
                            FROM question q
                            JOIN binding b
                                ON q.id = b.id
                                AND b.active = 1
                            WHERE b.owner = t.id
                        ) THEN 1
                        ELSE 0
                    END AS FLAG,
                    (
                        SELECT
                            COUNT(*)
                        FROM item i
                        WHERE i.owner = t.id
                            AND i.active = 1
                    ) AS TOTAL
                FROM task t
                LEFT JOIN (
                    SELECT
                        i.owner,
                        COUNT(*) AS TOTAL
                    FROM item i
                    GROUP BY
                        i.owner
                ) counts
                    ON counts.owner = t.id
                    AND counts.TOTAL &lt;&gt; 0
                WHERE t.active = 1
                <if test="keyword != null">
                    AND (
                        t.name LIKE CONCAT('%', #{keyword}, '%')
                        OR (
                            t.id BETWEEN 1 AND 9
                            AND NOT (
                                t.a = 1
                                OR t.b = 2
                            )
                        )
                    )
                </if>
                    AND t.created <![CDATA[<=]]> #{end}
                ORDER BY
                    CASE WHEN t.sort_no IS NULL THEN 1 ELSE 0 END,
                    t.sort_no,
                    t.id
            </select>
            """,
            leadingBlankLine = true,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertEquals(expected, result.xml)
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (keyword in listOf(null, "Andrew")) {
            assertSameSql(before, after, "query", mapOf("keyword" to keyword, "end" to 10))
        }
    }

    @Test
    fun testRecursiveAndNestedCtesWithDynamicPredicates() {
        val source = mapper(
            """
            <select id="tree" resultType="map">
                WITH RECURSIVE tree(id) AS (SELECT id FROM node WHERE parent_id = #{root}
                <if test="active"> AND active = 1 </if>
                UNION ALL SELECT n.id FROM node n JOIN tree t ON t.id = n.parent_id),
                chosen AS (WITH seeds(id) AS (VALUES (#{root}), (ABS(#{seed}))),
                matches AS (SELECT id FROM tree WHERE id IN (SELECT id FROM seeds)) SELECT id FROM matches)
                SELECT id FROM chosen
            </select>
            """,
        )
        val expected = mapper(
            """
            <select id="tree" resultType="map">
                WITH RECURSIVE
                    tree(id) AS (
                        SELECT
                            id
                        FROM node
                        WHERE parent_id = #{root}
                        <if test="active">
                            AND active = 1
                        </if>
                        UNION ALL
                        SELECT
                            n.id
                        FROM node n
                        JOIN tree t
                            ON t.id = n.parent_id
                    ),
                    chosen AS (
                        WITH
                            seeds(id) AS (
                                VALUES
                                    (#{root}),
                                    (ABS(#{seed}))
                            ),
                            matches AS (
                                SELECT
                                    id
                                FROM tree
                                WHERE id IN (
                                    SELECT
                                        id
                                    FROM seeds
                                )
                            )
                        SELECT
                            id
                        FROM matches
                    )
                SELECT
                    id
                FROM chosen
            </select>
            """,
            leadingBlankLine = true,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertEquals(expected, result.xml)
        assertEquals(result, format(result.xml))

        val before = configuration(source)
        val after = configuration(result.xml)
        for (active in listOf(false, true)) {
            assertSameSql(before, after, "tree", mapOf("root" to 7, "seed" to -2, "active" to active))
        }
    }

    @Test
    fun testPagedHierarchyWithRankedEventsAndOptionalFilters() {
        val source = mapper(
            """
            <select id="search" resultType="map">
                WITH RECURSIVE team_tree(id, depth) AS (SELECT id, 0 FROM team WHERE id = #{root}
                UNION ALL SELECT t.id, p.depth + 1 FROM team t JOIN team_tree p ON p.id = t.parent_id WHERE p.depth &lt; #{maxDepth}),
                ranked AS (SELECT e.task_id, e.status, ROW_NUMBER() OVER (PARTITION BY e.task_id ORDER BY e.created_at DESC, e.id DESC) AS rn FROM task_event e
                JOIN task t ON t.id = e.task_id JOIN team_tree p ON p.id = t.team_id)
                SELECT t.id, t.title, r.status FROM task t JOIN team_tree p ON p.id = t.team_id
                LEFT JOIN ranked r ON r.task_id = t.id AND r.rn = 1
                <bind name="pattern" value="keyword == null ? null : '%' + keyword + '%'"/>
                <where>
                    <choose>
                        <when test="mode == 'open'">AND r.status = 'OPEN'</when>
                        <when test="mode == 'pending'">AND (r.status = 'PENDING' OR r.status IS NULL)</when>
                        <otherwise>AND t.archived = 0</otherwise>
                    </choose>
                    <if test="keyword != null and keyword != ''">
                        AND (t.title LIKE #{pattern}
                        <if test="includeNotes"> OR EXISTS (SELECT 1 FROM task_note n WHERE n.task_id = t.id AND n.body LIKE #{pattern}) </if>
                        )
                    </if>
                    <foreach collection="priorities" item="priority" open="AND t.priority IN (" close=")" separator="," nullable="true">
                        #{priority}
                    </foreach>
                </where>
                ORDER BY CASE WHEN r.status IS NULL THEN 1 ELSE 0 END, t.priority DESC, t.id
                LIMIT #{limit} OFFSET #{offset}
            </select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertEquals(result, format(result.xml))
        assertTrue(result.xml.contains("        WITH RECURSIVE\n            team_tree(id, depth) AS (\n"))
        assertTrue(result.xml.contains("                        PARTITION BY e.task_id\n                        ORDER BY e.created_at DESC, e.id DESC\n"))
        assertTrue(result.xml.contains("        LEFT JOIN ranked r\n            ON r.task_id = t.id\n            AND r.rn = 1\n"))
        assertTrue(result.xml.contains("                        OR EXISTS (\n                            SELECT\n"))
        assertTrue(result.xml.contains("            t.priority DESC,\n            t.id\n        LIMIT #{limit}\n        OFFSET #{offset}\n"))

        val before = configuration(source)
        val after = configuration(result.xml)
        val schema = checkNotNull(javaClass.getResource("/fixtures/mybatis-hierarchy.sql")).readText()
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                schema.split(';').filter(String::isNotBlank).forEach { statement.execute(it) }
            }
            verifyPagedQueries(db, before, after)
        }
    }

    private data class RankedTask(val id: Int, val title: String, val status: String?, val priority: Int)

    private fun verifyPagedQueries(db: Connection, before: Configuration, after: Configuration) {
        val orderedTasks = listOf(
            RankedTask(101, "night shift dispatch", "OPEN", 3),
            RankedTask(104, "night shift archive", "OPEN", 3),
            RankedTask(105, "day shift follow-up", "CLOSED", 3),
            RankedTask(106, "night shift opening", "OPEN", 3),
            RankedTask(102, "day shift", "PENDING", 2),
            RankedTask(107, "overnight", "PENDING", 1),
            RankedTask(103, "night shift review", null, 1),
        )
        val modePredicates = mapOf(
            null to "t.archived = 0",
            "open" to "r.status = 'OPEN'",
            "pending" to "(r.status = 'PENDING' OR r.status IS NULL)",
        )
        fun withoutWhitespace(sql: String) = sql.filterNot(Char::isWhitespace)

        val priorityLists = listOf(null, emptyList(), listOf(2), listOf(1, 3))
        for ((mode, predicate) in modePredicates) {
            for (keyword in listOf(null, "", "night shift")) {
                for (includeNotes in listOf(false, true)) {
                    for (priorities in priorityLists) {
                        val filterValues = mutableListOf<Any>(4, 2)
                        val expectedWhere = buildString {
                            append("WHERE $predicate")
                            if (!keyword.isNullOrEmpty()) {
                                append(" AND (t.title LIKE ?")
                                filterValues.add("%$keyword%")
                                if (includeNotes) {
                                    append(" OR EXISTS (SELECT 1 FROM task_note n WHERE n.task_id = t.id AND n.body LIKE ?)")
                                    filterValues.add("%$keyword%")
                                }
                                append(")")
                            }
                            if (!priorities.isNullOrEmpty()) {
                                append(priorities.joinToString(", ", prefix = " AND t.priority IN (", postfix = ")") { "?" })
                                filterValues.addAll(priorities)
                            }
                        }
                        for ((limit, offset) in listOf(10 to 0, 1 to 1, 0 to 0)) {
                            val parameters = mapOf(
                                "root" to 4, "maxDepth" to 2, "mode" to mode, "keyword" to keyword,
                                "includeNotes" to includeNotes, "priorities" to priorities,
                                "limit" to limit, "offset" to offset,
                            )
                            val bound = assertSameSql(before, after, "search", parameters)
                            val filters = bound.sql.substringAfter("r.rn = 1").substringBefore("ORDER BY")
                            assertEquals(
                                withoutWhitespace(expectedWhere), withoutWhitespace(filters),
                                parameters.toString(),
                            )
                            val values = bound.parameterMappings.map { mapping ->
                                if (bound.hasAdditionalParameter(mapping.property)) {
                                    bound.getAdditionalParameter(mapping.property)
                                } else {
                                    parameters.getValue(mapping.property)
                                }
                            }
                            assertEquals(filterValues + listOf(limit, offset), values, parameters.toString())
                            val expectedRows = orderedTasks.filter { task ->
                                val matchesMode = when (mode) {
                                    "open" -> task.status == "OPEN"
                                    "pending" -> task.status == "PENDING" || task.status == null
                                    else -> task.id != 104
                                }
                                val matchesKeyword = keyword.isNullOrEmpty() || keyword in task.title ||
                                    includeNotes && task.id == 102
                                matchesMode && matchesKeyword && (priorities.isNullOrEmpty() || task.priority in priorities)
                            }.drop(offset).take(limit).map { listOf(it.id, it.title, it.status) }
                            for (config in listOf(before, after)) {
                                assertEquals(expectedRows, queryRows(db, config, "search", parameters), parameters.toString())
                            }
                        }
                    }
                }
            }
        }
    }

    private fun queryRows(
        db: Connection,
        config: Configuration,
        id: String,
        parameters: Map<String, Any?>,
    ): List<List<Any?>> {
        val mapped = config.getMappedStatement("sample.Mapper.$id")
        val bound = mapped.getBoundSql(parameters)
        return db.prepareStatement(bound.sql).use { statement ->
            config.newParameterHandler(mapped, parameters, bound).setParameters(statement)
            statement.executeQuery().use { rows ->
                val columns = 1..rows.metaData.columnCount
                buildList { while (rows.next()) add(columns.map { rows.getObject(it) }) }
            }
        }
    }

    @Test
    fun testDistinctOnAndCommentsInMultiKeywordClauses() {
        val source = mapper(
            """
            <select id="latest" resultType="map">
                WITH totals AS (SELECT task_id, COUNT(*) AS total FROM task_event GROUP /* by task */ BY task_id)
                SELECT DISTINCT ON (e.task_id) e.task_id, e.status, t.total FROM task_event e
                LEFT /* optional totals */ JOIN totals t ON t.task_id = e.task_id
                ORDER /* latest event first */ BY e.task_id, e.created_at DESC, e.id DESC
            </select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("                GROUP /* by task */ BY\n                    task_id\n"), result.xml)
        assertTrue(result.xml.contains("        SELECT DISTINCT ON (e.task_id)\n            e.task_id,\n            e.status,\n            t.total\n"), result.xml)
        assertTrue(result.xml.contains("        LEFT /* optional totals */ JOIN totals t\n            ON t.task_id = e.task_id\n"), result.xml)
        assertTrue(result.xml.contains("        ORDER /* latest event first */ BY\n            e.task_id,\n            e.created_at DESC,\n            e.id DESC\n"), result.xml)
        assertEquals(result, format(result.xml))
        assertSameSql(configuration(source), configuration(result.xml), "latest", emptyMap())
    }

    @Test
    fun testSubqueriesThatStartWithDynamicBranches() {
        val source = mapper(
            """
            <select id="dynamicSources" resultType="map">
                WITH candidates AS (<choose>
                    <when test="archived">SELECT id, owner_id FROM archive_task</when>
                    <otherwise>SELECT id, owner_id FROM live_task</otherwise>
                </choose>)
                SELECT c.id, owner.name FROM candidates c LEFT JOIN (<choose>
                    <when test="archived">SELECT id, name FROM archive_user</when>
                    <otherwise>SELECT id, name FROM live_user</otherwise>
                </choose>) owner ON owner.id = c.owner_id
                WHERE EXISTS (<if test="audited">SELECT 1 FROM task_audit a WHERE a.task_id = c.id</if>
                    <if test="!audited">SELECT 1 FROM task_note n WHERE n.task_id = c.id</if>)
                AND c.id IN (<foreach collection="ids" item="id" separator=",">#{id}</foreach>)
            </select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("            candidates AS (\n                <choose>\n"), result.xml)
        assertTrue(result.xml.contains("        LEFT JOIN (\n            <choose>\n"), result.xml)
        assertTrue(result.xml.contains("                <otherwise>\n                    SELECT\n                        id,\n                        name\n"), result.xml)
        assertTrue(result.xml.contains("        ) owner\n            ON owner.id = c.owner_id\n"), result.xml)
        assertTrue(result.xml.contains("        WHERE EXISTS (\n            <if test=\"audited\">\n                SELECT\n                    1\n"), result.xml)
        assertTrue(result.xml.contains("        )\n            AND c.id IN ("), result.xml)
        assertEquals(result, format(result.xml))

        val before = configuration(source)
        val after = configuration(result.xml)
        for (archived in listOf(false, true)) {
            for (audited in listOf(false, true)) {
                for (ids in listOf(listOf(7), listOf(7, 9))) {
                    assertSameSql(before, after, "dynamicSources", mapOf("archived" to archived, "audited" to audited, "ids" to ids))
                }
            }
        }
    }

    @Test
    fun testCtesWithQuotedNamesAndCommentsBeforeMainUpdate() {
        val source = mapper(
            """
            <update id="touch">
                WITH "first"(id) AS NOT MATERIALIZED (SELECT id FROM task),
                <!-- Keep comment with the next definition -->
                second AS (SELECT id FROM "first") UPDATE task SET done = 1 WHERE id IN (SELECT id FROM second)
            </update>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("        WITH\n            \"first\"(id) AS NOT MATERIALIZED (\n"))
        assertTrue(result.xml.contains("            ),\n            <!-- Keep comment with the next definition -->\n            second AS (\n"))
        assertTrue(result.xml.contains("            )\n        UPDATE task\n        SET\n"))
        assertEquals(result, format(result.xml))
        assertSameSql(configuration(source), configuration(result.xml), "touch", emptyMap())
    }

    @Test
    fun testSharedSqlFragmentPreservesCustomTrimOverridesAcrossMappers() {
        val fragment = "<sql id=\"predicate\"> AND  active = #{active} </sql>"
        val shared = mapper(fragment)
        val query = mapper(
            """
            <select id="shared" resultType="map">SELECT id FROM task
                <trim prefix="WHERE" prefixOverrides="AND  |OR "><include refid="sample.Mapper.predicate"/></trim>
            </select>
            """,
        ).replace("namespace=\"sample.Mapper\"", "namespace=\"consumer.Mapper\"")
        val formattedShared = format(shared)
        val formattedQuery = format(query)
        assertTrue(formattedShared.xml.contains(fragment))
        assertEquals(emptyList<String>(), formattedQuery.skipped)
        val before = configuration(shared, query).getMappedStatement("consumer.Mapper.shared")
        val after = configuration(formattedShared.xml, formattedQuery.xml).getMappedStatement("consumer.Mapper.shared")
        val parameters = mapOf("active" to 1)
        assertEquals(sqlTokens(before.getBoundSql(parameters)), sqlTokens(after.getBoundSql(parameters)))
        assertEquals(
            before.getBoundSql(parameters).parameterMappings.map { it.property },
            after.getBoundSql(parameters).parameterMappings.map { it.property },
        )
        assertTrue(after.getBoundSql(parameters).sql.contains(Regex("WHERE\\s+active = \\?")))
    }

    @Test
    fun testTrimPrefixSpaceSuppliedAcrossOptionalTag() {
        val source = mapper(
            """
            <select id="query" resultType="map">SELECT id FROM task
                <trim prefix="WHERE" prefixOverrides="AND "> AND  <if test="enabled"> active = 1 AND </if> id = #{id} </trim>
            </select>
            <select id="conditionalPrefix" resultType="map">SELECT id FROM task
                <trim prefix="WHERE" prefixOverrides="AND "><if test="enabled"> AND </if> id = #{id} </trim>
            </select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("<trim prefix=\"WHERE\" prefixOverrides=\"AND \"> AND  <if"))
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (enabled in listOf(false, true)) {
            val parameters = mapOf("enabled" to enabled, "id" to 1)
            assertSameSql(before, after, "query", parameters)
            assertSameSql(before, after, "conditionalPrefix", parameters)
        }
    }

    @Test
    fun testNestedTrimCanJoinAdjacentSqlTokens() {
        val source = mapper(
            """
            <select id="trimAfter" resultType="map">SELECT id FROM task
                <where>AND version = 2<trim suffixOverrides=","> .5, </trim></where>
            </select>
            <select id="trimBefore" resultType="map">SELECT id FROM task
                <where>AND version = <trim prefixOverrides="OR "> OR 2 </trim>.5</where>
            </select>
            <select id="adjacentTags" resultType="map">SELECT id FROM task
                <where>AND version = <trim> 2 </trim><if test="fraction">.5</if></where>
            </select>
            <select id="adjacentChoice" resultType="map">SELECT id FROM task
                <where>AND version = 2<choose>
                    <when test="fraction">.5</when><otherwise>.0</otherwise>
                </choose></where>
            </select>
            <select id="spacedTrim" resultType="map">SELECT id FROM task
                <where>AND archived = 0 <trim prefix="AND" suffixOverrides=","> version = #{version}, </trim></where>
            </select>
            """,
        )
        val result = format(source)
        val adjacent = listOf("trimAfter", "trimBefore", "adjacentTags", "adjacentChoice")
        assertEquals(adjacent, result.skipped)
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (id in adjacent) {
            val bound = assertSameSql(before, after, id, mapOf("fraction" to true))
            assertTrue(Regex("version\\s*=\\s*2\\.5").containsMatchIn(bound.sql), bound.sql)
        }
        assertSameSql(before, after, "adjacentTags", mapOf("fraction" to false))
        assertSameSql(before, after, "adjacentChoice", mapOf("fraction" to false))
        assertSameSql(before, after, "spacedTrim", mapOf("version" to 2.5))
    }

    @Test
    fun testLineCommentsNearTrimAndXmlMarkup() {
        val source = mapper(
            """
            <sql id="activeFragment"> AND active = 1 -- pending filter
            </sql>
            <select id="trimSameLine" resultType="int">
                SELECT id FROM task <where>AND active = 1 -- pending filter
                </where> AND id = 2
                ORDER BY id
            </select>
            <select id="trimNextLine" resultType="int">
                SELECT id FROM task <where>AND active = 1 -- pending filter
                </where>
                AND id = 2 ORDER BY id
            </select>
            <select id="conditionalTrim" resultType="int">
                SELECT id FROM task <where>
                    AND active = 1
                    <if test="note"> -- pending filter
                    </if>
                </where> AND id = 2
                ORDER BY id
            </select>
            <select id="cdataTrim" resultType="int">
                SELECT id FROM task <where>AND active = 1 <![CDATA[-- pending filter
                ]]></where> AND id = 2
                ORDER BY id
            </select>
            <select id="choiceTrim" resultType="int">
                SELECT id FROM task <choose>
                    <when test="note"><where>AND active = 1 -- pending filter
                    </where></when>
                    <otherwise>WHERE active = 1</otherwise>
                </choose> AND id = 2
                ORDER BY id
            </select>
            <select id="includedTrim" resultType="int">
                SELECT id FROM task <where><include refid="activeFragment"/></where> AND id = 2
                ORDER BY id
            </select>
            <select id="xmlInsideLineComment" resultType="int">
                SELECT id FROM task -- line comment <!-- generator data
                    SELECT alpha, beta FROM template
                --> WHERE active = 1
                ORDER BY id
            </select>
            <select id="processingInstruction" resultType="int">
                SELECT id <?mapper-tool SELECT alpha, beta FROM template?> FROM task ORDER BY id
            </select>
            """,
        )
        val result = format(source)
        assertEquals(listOf("trimSameLine", "conditionalTrim", "cdataTrim", "choiceTrim", "includedTrim", "xmlInsideLineComment"), result.skipped)
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        val expected = mapOf(
            "trimSameLine" to listOf(1, 2), "trimNextLine" to listOf(2), "cdataTrim" to listOf(1, 2),
            "includedTrim" to listOf(1, 2), "xmlInsideLineComment" to listOf(1, 2, 3), "processingInstruction" to listOf(1, 2, 3),
        )
        for (id in expected.keys) {
            assertSameSql(before, after, id, emptyMap())
        }
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute("CREATE TABLE task (id INTEGER, active INTEGER)")
                statement.execute("INSERT INTO task VALUES (1, 1), (2, 1), (3, 0)")
            }
            for (config in listOf(before, after)) {
                for ((id, ids) in expected) {
                    assertEquals(ids.map(::listOf), queryRows(db, config, id, emptyMap()), id)
                }
                for (id in listOf("conditionalTrim", "choiceTrim")) {
                    assertEquals(listOf(listOf(2)), queryRows(db, config, id, mapOf("note" to false)), id)
                    assertEquals(listOf(listOf(1), listOf(2)), queryRows(db, config, id, mapOf("note" to true)), id)
                }
            }
        }
    }

    @Test
    fun testLongQuotedTextAndCdataKeepExactValues() {
        val largeValue = "界's \"ON\"  , CASE ? ".repeat(1500)
        val sqlLiteral = largeValue.replace("'", "''")
        val source = mapper(
            """
            <select id="longLiteral" resultType="map">SELECT '$sqlLiteral' AS "payload, SELECT", <![CDATA['x&y < z']]> AS raw,
                #{input,jdbcType=VARCHAR} AS bound <!-- XML comment with SELECT id, name FROM t -->
            </select>
            <select id="wholeCdata" resultType="map"><![CDATA[SELECT '$sqlLiteral' AS 'payload', '&amp; <' AS raw]]></select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        val input = "空白  \n引号 ' \" & 数据"
        val parameters = mapOf("input" to input)
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            for (config in listOf(before, after)) {
                assertEquals(listOf(listOf(largeValue, "x&y < z", input)), queryRows(db, config, "longLiteral", parameters))
                assertEquals(listOf(listOf(largeValue, "&amp; <")), queryRows(db, config, "wholeCdata", emptyMap()))
            }
        }
    }

    @Test
    fun testIncompleteSqlLeavesOtherDefinitionsIntact() {
        val source = mapper(
            """
            <?mapper-tool first-pass keep-spacing?>
            <resultMap id="mapping" type="map">
                <id property="id" column="ID"/>
                <association property="owner" javaType="map"><result property="name" column="OWNER_NAME"/></association>
                <collection property="tasks" ofType="map"><id property="id" column="TASK_ID"/></collection>
            </resultMap>
            <sql id="opaque"><![CDATA[  t.id,  t.name ]]></sql>
            <select id="incomplete" resultMap="mapping">SELECT id FROM (SELECT id FROM task</select>
            <select id="quoted" resultType="map">SELECT 'not finished</select>
            <select id="unknown" resultType="map"><custom>SELECT 9</custom></select>
            <!-- this definition remains available while its neighbors are being edited -->
            <select id="healthy" resultType="map">SELECT 1 AS ID, '保留' AS TEXT</select>
            """,
        )
        val result = format(source)
        assertEquals(listOf("incomplete", "quoted", "unknown"), result.skipped)
        assertTrue(result.xml.contains("        SELECT\n            1 AS ID,\n            '保留' AS TEXT\n"), result.xml)
        assertEquals(result, format(result.xml))
    }

    @Test
    fun testMalformedXmlLeavesUnfinishedStatementAlone() {
        val unfinished = """<select id="unfinished" resultType="int">SELECT id FROM task <if test="enabled">WHERE id = #{id}</select>"""
        val source = mapper(
            """
            <select id="healthy" resultType="int">SELECT 1 FROM task</select>
            $unfinished
            """,
        )
        val result = format(source)
        assertEquals(listOf("unfinished"), result.skipped)
        assertTrue(result.xml.contains(unfinished), result.xml)
        assertTrue(result.xml.contains("        SELECT\n            1\n        FROM task\n"), result.xml)
        assertEquals(result, format(result.xml))
    }

    @Test
    fun testDialectLiteralsAndNestedCommentsStayIntact() {
        val oracle = "q'[don't, it's ok]'"
        val national = "NQ'!keep, it!'"
        val dollar = "\$body\$a, b\n            SELECT 'x'\$body\$"
        val emptyTag = "\$\$x, 'y'\$\$"
        val comment = "/* outer /* inner */ still, comment */"
        val source = mapper(
            """
            <select id="oracle" resultType="map">SELECT $oracle AS text_value, $national AS national_value FROM dual</select>
            <select id="postgres" resultType="map">SELECT $comment DOLLAR_LITERAL AS text_value, $emptyTag AS other_value FROM task</select>
            """,
        ).replace("DOLLAR_LITERAL", dollar)
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("            $oracle AS text_value,\n            $national AS national_value"))
        assertTrue(result.xml.contains("$comment $dollar AS text_value,\n            $emptyTag AS other_value"))
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        assertSameSql(before, after, "oracle", emptyMap())
        assertSameSql(before, after, "postgres", emptyMap())
    }

    @Test
    fun testDynamicCteAndRecursiveSearchCycle() {
        val source = mapper(
            """
            <select id="optional" resultType="map">
                WITH <if test="extra">optional AS (SELECT #{id} AS id), </if>
                base AS (SELECT id FROM task) SELECT id FROM base
            </select>
            <select id="recursive" resultType="map">
                WITH RECURSIVE tree(id, parent_id) AS (
                    SELECT id, parent_id FROM node WHERE parent_id IS NULL
                    UNION ALL SELECT n.id, n.parent_id FROM node n JOIN tree t ON n.parent_id = t.id
                ) SEARCH DEPTH FIRST BY id, parent_id SET seq CYCLE id, parent_id SET cycle USING path,
                chosen AS (SELECT id FROM tree) SELECT id FROM chosen
            </select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("        WITH\n            <if test=\"extra\">\n                optional AS (\n"))
        assertTrue(result.xml.contains("            </if>\n            base AS (\n"))
        assertTrue(result.xml.contains("            SEARCH DEPTH FIRST BY id, parent_id SET seq\n"))
        assertTrue(result.xml.contains("            CYCLE id, parent_id SET cycle USING path,\n            chosen AS (\n"))
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (extra in listOf(false, true)) {
            assertSameSql(before, after, "optional", mapOf("extra" to extra, "id" to 7))
        }
        assertSameSql(before, after, "recursive", emptyMap())
    }

    @Test
    fun testComplexDmlAndNamedWindows() {
        val source = mapper(
            """
            <insert id="batch">INSERT INTO task (id, name) VALUES (1, 'A'), (2, 'B') ON DUPLICATE KEY UPDATE name = VALUES(name)</insert>
            <update id="merge">MERGE INTO task t USING stage s ON t.id = s.id WHEN MATCHED AND s.active = 1 THEN UPDATE SET name = s.name WHEN NOT MATCHED THEN INSERT (id, name) VALUES (s.id, s.name)</update>
            <select id="windows" resultType="map">SELECT SUM(score) OVER w FROM task WINDOW w AS (PARTITION BY group_id ORDER BY id ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW), w2 AS (ORDER BY id) ORDER BY id</select>
            <select id="values" resultType="map">SELECT v.id FROM (VALUES (1, 'A'), (#{id}, 'B')) v(id, name)</select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("        VALUES\n            (1, 'A'),\n            (2, 'B')\n"))
        assertTrue(result.xml.contains("        ON DUPLICATE KEY UPDATE name = VALUES(name)"))
        assertTrue(result.xml.contains("        USING stage s\n            ON t.id = s.id\n        WHEN MATCHED"))
        assertTrue(result.xml.contains("            SET\n                name = s.name\n        WHEN NOT MATCHED"))
        assertTrue(result.xml.contains("        WINDOW\n            w AS (\n                PARTITION BY group_id\n"))
        assertTrue(result.xml.contains("                ORDER BY id\n                ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW\n            ),\n            w2 AS (\n"))
        assertTrue(result.xml.contains("        FROM (\n            VALUES\n                (1, 'A'),\n                (#{id}, 'B')\n        ) v"))
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (id in listOf("batch", "merge", "windows", "values")) {
            assertSameSql(before, after, id, mapOf("id" to 3))
        }
    }

    @Test
    fun testDatabaseLifecycleAcrossStatementTypesAndDynamicParameters() {
        val shared = mapper(
            """<sql id="fields"> ${'$'}{alias}.id, ${'$'}{alias}.title, ${'$'}{alias}.priority, ${'$'}{alias}.label </sql>""",
        ).replace("sample.Mapper", "shared.Mapper")
        val source = checkNotNull(javaClass.getResource("/fixtures/mybatis-write.xml")).readText()
        val result = format(source)
        val formattedShared = format(shared)
        assertEquals(emptyList<String>(), result.skipped)
        assertEquals(result, format(result.xml))
        assertEquals(formattedShared, format(formattedShared.xml))
        for (databaseId in listOf(null, "sqlite")) {
            val before = configuration(shared, source, databaseId = databaseId)
            val after = configuration(formattedShared.xml, result.xml, databaseId = databaseId)
            for (config in listOf(before, after)) {
                assertEquals(databaseId, config.getMappedStatement("sample.Mapper.read").databaseId)
                config.setCallSettersOnNulls(true)
                verifyDatabaseWrites(config)
            }
        }
    }

    private data class TaskRow(val id: Int, val title: String, val priority: Int, val label: String?) {
        fun parameters(): Map<String, Any?> = mapOf("id" to id, "title" to title, "priority" to priority, "label" to label)
    }

    private fun verifyDatabaseWrites(config: Configuration) {
        val batchWithConflict = TaskRow(1, "原样 '保存'", 3, null)
        val newBatchRow = TaskRow(3, "第二行", 2, "旧值")
        val factory = DefaultSqlSessionFactory(config)
        for (batch in listOf(listOf(batchWithConflict), listOf(batchWithConflict, newBatchRow))) {
            for (targets in listOf(null, emptyList(), listOf(1), listOf(1, 3))) {
                for (label in listOf(null, "新值 \"引号\"")) {
                    for (cutoff in listOf(null, 3, 6)) {
                        verifyDatabaseWrite(factory, batch, targets, label, cutoff)
                    }
                }
            }
        }
    }

    private fun verifyDatabaseWrite(
        factory: DefaultSqlSessionFactory,
        batch: List<TaskRow>,
        targets: List<Int>?,
        label: String?,
        cutoff: Int?,
    ) {
        val case = "databaseId=${factory.configuration.databaseId}, batch=$batch, targets=$targets, label=$label, cutoff=$cutoff"
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute("CREATE TABLE task (id INTEGER PRIMARY KEY, title TEXT, priority INTEGER, label TEXT)")
                statement.execute("INSERT INTO task VALUES (1, 'replace', 1, 'replaced'), (2, 'keep', 6, NULL)")
            }
            factory.openSession(db).use { session ->
                val rows = (batch + TaskRow(2, "keep", 6, null)).sortedBy(TaskRow::id)
                val upsert = mapOf("rows" to batch.map(TaskRow::parameters))
                assertEquals(batch.size, session.insert("sample.Mapper.upsert", upsert), case)
                val generated = TaskRow(rows.last().id + 1, "生成主键", 4, null)
                val create = mutableMapOf("title" to generated.title, "label" to generated.label)
                assertEquals(1, session.insert("sample.Mapper.create", create), case)
                assertEquals(generated.id, create["id"], case)

                val initialRows = rows + generated
                val raised = initialRows.filter { targets.isNullOrEmpty() || it.id in targets }
                val afterRaise = initialRows.map { row ->
                    if (row in raised) row.copy(priority = row.priority + 2, label = label ?: row.label) else row
                }
                val update = mapOf("targets" to targets, "label" to label, "increment" to 1)
                assertEquals(raised.size, session.update("sample.Mapper.raise", update), case)
                assertEquals(afterRaise.map(TaskRow::parameters), session.selectList<Map<String, Any?>>("sample.Mapper.read"), case)

                val remaining = afterRaise.filter { cutoff == null || it.priority > cutoff }
                assertEquals(afterRaise.size - remaining.size, session.delete("sample.Mapper.prune", mapOf("cutoff" to cutoff)), case)
                assertEquals(remaining.map(TaskRow::parameters), session.selectList<Map<String, Any?>>("sample.Mapper.read"), case)
            }
        }
    }

    @Test
    fun testFullStatementCdataAndInlineOperator() {
        val source = mapper(
            """
            <select id="cdata" resultType="map"><![CDATA[SELECT id, name FROM task WHERE score <= #{max} AND name = 'a, b']]></select>
            <select id="operator" resultType="map">SELECT id FROM task WHERE score <![CDATA[<=]]> #{max}</select>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("        <![CDATA[\n            SELECT\n                id,\n                name\n"))
        assertTrue(result.xml.contains("            WHERE score <= #{max}\n                AND name = 'a, b'\n        ]]>"))
        assertTrue(result.xml.contains("WHERE score <![CDATA[<=]]> #{max}"))
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (id in listOf("cdata", "operator")) {
            assertSameSql(before, after, id, mapOf("max" to 3))
        }
    }

    @Test
    fun testAllXmlDynamicTagsAndDml() {
        val source = mapper(
            """
            <sql id="columns"> id, ${'$'}{alias}.name </sql>
            <select id="read" resultType="map">SELECT
            <include refid="columns"><property name="alias" value="t"/></include>
            FROM task t
            <bind name="pattern" value="name == null ? null : '%' + name + '%'"/>
            <where>
            <choose><when test="name != null">AND t.name LIKE #{pattern}</when>
            <when test="onlyActive">AND t.active = 1</when>
            <otherwise>AND t.active = 0</otherwise></choose>
            <trim prefix="AND (" suffix=")" prefixOverrides="OR ">
            <if test="ids != null and !ids.isEmpty()">OR t.id IN
            <foreach collection="ids" item="id" open="(" close=")" separator="," nullable="true">#{id}</foreach>
            </if>
            <if test="name != null">OR t.owner = #{name}</if>
            </trim>
            </where>
            </select>
            <insert id="create">
            <selectKey keyProperty="id" resultType="long" order="BEFORE">SELECT 1</selectKey>
            INSERT INTO task (id, name) VALUES
            <foreach collection="rows" item="row" separator=",">
            (#{row.id}, #{row.name})
            </foreach>
            </insert>
            <update id="write">UPDATE task
            <set><if test="name != null">name = #{name},</if> active = 1, </set>
            WHERE id = #{id}
            </update>
            <delete id="remove">DELETE FROM task <where><if test="id != null">AND id = #{id}</if></where></delete>
            """,
        )
        val result = format(source)
        assertEquals(emptyList<String>(), result.skipped)
        assertTrue(result.xml.contains("order=\"BEFORE\""))
        assertTrue(result.xml.contains("<include refid=\"columns\"><property name=\"alias\" value=\"t\"/></include>"))
        assertTrue(result.xml.contains("<otherwise>\n"))
        assertTrue(result.xml.contains("<foreach collection=\"ids\""))
        assertEquals(result, format(result.xml))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (name in listOf(null, "Andrew")) {
            for (ids in listOf(null, emptyList(), listOf(1), listOf(1, 2))) {
                for (onlyActive in listOf(true, false)) {
                    assertSameSql(before, after, "read", mapOf("name" to name, "ids" to ids, "onlyActive" to onlyActive))
                }
            }
            assertSameSql(before, after, "write", mapOf("id" to 1, "name" to name))
        }
        assertSameSql(before, after, "create!selectKey", emptyMap())
        assertSameSql(before, after, "create", mapOf("rows" to listOf(
            mapOf("id" to 1, "name" to "a"),
            mapOf("id" to 2, "name" to "b"),
        )))
        assertSameSql(before, after, "remove", mapOf("id" to 1))
        assertSameSql(before, after, "remove", emptyMap())
    }

    @Test
    fun testPreservesCustomOverridesAndSkipsUnsupportedStatements() {
        val source = mapper(
            """
            <resultMap id="mapping" type="map"><result column="ID" property="id"/></resultMap>
            <select id="custom" lang="custom">SELECT id FROM task</select>
            <select id="unknown"><custom>id</custom></select>
            <select id="trim" resultType="map">SELECT id FROM task
            <trim prefix="WHERE" prefixOverrides="AND  active = 1 OR "><if test="enabled">AND  active = 1 OR id = #{id}</if></trim>
            </select>
            """,
        )
        val result = format(source)
        assertEquals(listOf("custom", "unknown"), result.skipped)
        assertTrue(result.xml.contains("<resultMap id=\"mapping\" type=\"map\"><result column=\"ID\" property=\"id\"/></resultMap>"))
        assertTrue(result.xml.contains("<select id=\"custom\" lang=\"custom\">SELECT id FROM task</select>"))
        assertTrue(result.xml.contains("<if test=\"enabled\">AND  active = 1 OR id = #{id}</if>"))
        assertEquals(result, format(result.xml))
    }

    @Test
    fun testChooseMergesClauseAndPreservesCommentsAndRawIncludes() {
        val source = mapper(
            """
            <sql id="predicate"> OR t.active = 1 </sql>
            <select id="query" resultType="map">SELECT id FROM task t
            <choose><when test="active">WHERE active = 1</when>
            <otherwise>WHERE active = 0</otherwise></choose>
            AND id &gt; #{min}
            </select>
            <select id="includes" resultType="map">
            SELECT id FROM task t WHERE id = #{min} -- comment
            <trim prefix="AND (" suffix=")" prefixOverrides="OR ">
            <include refid="predicate"/>
            <if test="active">OR t.active = 0</if>
            </trim>
            AND id &lt; 9
            </select>
            <select id="ambiguous" resultType="map">SELECT id FROM task
            <trim prefix="WHERE"><include refid="other.Mapper.predicate"/></trim>
            </select>
            """,
        )
        val result = format(source)
        assertEquals(listOf("ambiguous"), result.skipped)
        assertTrue(result.xml.contains("</choose>\n            AND id &gt; #{min}"))
        assertTrue(result.xml.contains("-- comment\n"))
        assertEquals(result, format(result.xml))
        val resolvable = Regex("""(?s)    <select id="ambiguous".*?</select>\n""")
        val before = configuration(source.replace(resolvable, ""))
        val after = configuration(result.xml.replace(resolvable, ""))
        for (active in listOf(false, true)) {
            val parameters = mapOf("min" to 2, "active" to active)
            assertSameSql(before, after, "query", parameters)
            assertSameSql(before, after, "includes", parameters)
        }
    }

    @Test
    fun testNestedForeachAndTrimTokenBoundaries() {
        val source = mapper(
            """
            <select id="groups" resultType="map">SELECT id FROM task
            WHERE state = 'OPEN'
            <trim prefix="AND (" suffix=")" prefixOverrides="OR ">
            <foreach collection="groups" item="group" separator=" OR ">
            id IN
            <foreach collection="group" item="id" open="(" close=")" separator=",">#{id}</foreach>
            </foreach>
            </trim>
            </select>
            <select id="adjacent" resultType="map">SELECT id FROM task
            <where>AND<if test="enabled"> id = #{id}</if></where>
            </select>
            """,
        )
        val result = format(source)
        assertEquals(listOf("adjacent"), result.skipped)
        assertEquals(result, format(result.xml))
        assertTrue(result.xml.contains("<foreach collection=\"group\""))
        assertTrue(result.xml.contains("<where>AND<if test=\"enabled\"> id = #{id}</if></where>"))
        val before = configuration(source)
        val after = configuration(result.xml)
        for (groups in listOf(emptyList(), listOf(listOf(1)), listOf(listOf(1, 2), listOf(3)))) {
            assertSameSql(before, after, "groups", mapOf("groups" to groups))
        }
    }

    @Test
    fun testNestedMapForeachAcrossNullabilityAndEmptyBranches() {
        val source = mapper(
            """
            <select id="byGroup" resultType="int">
                SELECT id FROM task t
                <where>
                    AND t.active = 1
                    <trim prefix="AND (" suffix=")" prefixOverrides="OR ">
                        <foreach collection="groups" index="group" item="ids" NULLABLE>
                            <if test="ids != null and !ids.isEmpty()">
                                OR (t.category = #{group} AND t.id IN
                                    <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
                                )
                            </if>
                        </foreach>
                    </trim>
                </where>
                ORDER BY t.id
            </select>
            """,
        )
        val groups = listOf(
            null to listOf(1, 2, 3),
            emptyMap<String, List<Int>?>() to listOf(1, 2, 3),
            mapOf("A" to null, "B's" to emptyList<Int>()) to listOf(1, 2, 3),
            mapOf("A" to listOf(2, 4)) to listOf(2),
            linkedMapOf("discard" to emptyList(), "B's" to listOf(3), "A" to listOf(1, 2)) to listOf(1, 2, 3),
            mapOf("missing" to listOf(1, 3)) to emptyList(),
        )
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute("CREATE TABLE task (id INTEGER, category TEXT, active INTEGER)")
                statement.execute("INSERT INTO task VALUES (1, 'A', 1), (2, 'A', 1), (3, 'B''s', 1), (4, 'A', 0)")
            }
            for (nullable in listOf(null, true, false)) {
                val xml = source.replace("NULLABLE", nullable?.let { "nullable=\"$it\"" }.orEmpty())
                val result = format(xml)
                assertEquals(emptyList<String>(), result.skipped)
                assertEquals(result, format(result.xml))
                for (globalNullable in listOf(false, true)) {
                    val before = configuration(xml).apply { setNullableOnForEach(globalNullable) }
                    val after = configuration(result.xml).apply { setNullableOnForEach(globalNullable) }
                    for ((input, expected) in groups) {
                        val parameters = mapOf("groups" to input)
                        val case = "nullable=$nullable, globalNullable=$globalNullable, groups=$input"
                        for (config in listOf(before, after)) {
                            if (input == null && !(nullable ?: globalNullable)) {
                                assertThrows(BuilderException::class.java) { queryRows(db, config, "byGroup", parameters) }
                            } else {
                                assertEquals(expected.map(::listOf), queryRows(db, config, "byGroup", parameters), case)
                            }
                        }
                        if (input != null || (nullable ?: globalNullable)) {
                            assertSameSql(before, after, "byGroup", parameters)
                        }
                    }
                }
            }
        }
    }

    private fun mapper(body: String, leadingBlankLine: Boolean = false): String =
        """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" "https://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="sample.Mapper">
${if (leadingBlankLine) "\n" else ""}${body.trimIndent().prependIndent("    ")}
</mapper>
"""

    private data class Formatted(val xml: String, val skipped: List<String>)

    private fun xmlFile(source: String): XmlFile =
        PsiFileFactory.getInstance(project).createFileFromText("Mapper.xml", XmlFileType.INSTANCE, source) as XmlFile

    private fun format(source: String): Formatted = ReadAction.compute<Formatted, RuntimeException> {
        val file = xmlFile(source)
        val mapper = checkNotNull(file.myBatisMapper)
        val result = formatMapper(mapper, source)
        assertTrue(result.edits.zipWithNext().all { (left, right) -> left.range.endOffset <= right.range.startOffset })
        val formatted = StringBuilder(source)
        for (edit in result.edits.asReversed()) {
            formatted.replace(edit.range.startOffset, edit.range.endOffset, edit.text)
        }
        val xml = formatted.toString()
        val formattedFile = xmlFile(xml)
        val formattedMapper = checkNotNull(formattedFile.myBatisMapper)
        assertEquals(source.filterNot(Char::isWhitespace), xml.filterNot(Char::isWhitespace))
        assertEquals(source.substring(0, mapper.textRange.startOffset), xml.substring(0, formattedMapper.textRange.startOffset))
        assertEquals(source.substring(mapper.textRange.endOffset), xml.substring(formattedMapper.textRange.endOffset))
        assertEquals(xmlMarkup(mapper), xmlMarkup(formattedMapper))
        assertEquals(mapper.subTags.size, formattedMapper.subTags.size)
        for ((original, revised) in mapper.subTags.zip(formattedMapper.subTags)) {
            if (original.name !in setOf("select", "insert", "update", "delete") ||
                (original.getAttributeValue("id") ?: original.name) in result.skippedIds
            ) {
                assertEquals(original.text, revised.text, original.getAttributeValue("id"))
            }
        }
        Formatted(xml, result.skippedIds)
    }

    private fun xmlMarkup(mapper: XmlTag): List<String> = PsiTreeUtil.collectElements(mapper) {
        it is XmlTag || it is XmlComment || it is XmlProcessingInstruction
    }.flatMap { element ->
        if (element is XmlTag && !element.isEmpty) {
            val start = element.textRange.startOffset
            val body = element.value.textRange
            listOf(start to element.text.substring(0, body.startOffset - start), body.endOffset to element.text.substring(body.endOffset - start))
        } else {
            listOf(element.textRange.startOffset to element.text)
        }
    }.sortedBy { it.first }.map { it.second }

    private fun configuration(vararg sources: String, databaseId: String? = null): Configuration {
        val configuration = Configuration()
        configuration.databaseId = databaseId
        for ((index, source) in sources.withIndex()) {
            source.byteInputStream().use {
                XMLMapperBuilder(it, configuration, "Mapper$index.xml", configuration.sqlFragments).parse()
            }
        }
        return configuration
    }

    private fun assertSameSql(
        before: Configuration,
        after: Configuration,
        id: String,
        parameters: Map<String, Any?>,
    ): BoundSql {
        val original = before.getMappedStatement("sample.Mapper.$id").getBoundSql(parameters)
        val formatted = after.getMappedStatement("sample.Mapper.$id").getBoundSql(parameters)
        assertEquals(sqlTokens(original), sqlTokens(formatted), parameters.toString())
        assertEquals(original.parameterMappings.map { it.property }, formatted.parameterMappings.map { it.property }, parameters.toString())
        return formatted
    }

    private fun sqlTokens(sql: BoundSql): List<String> =
        tokenizeSql(sql.sql, xml = false).tokens.map { if (it.isLineComment) it.text.trimEnd() else it.text }
}
