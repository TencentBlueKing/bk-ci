/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.project.service.patrol

import com.tencent.devops.project.pojo.DeptInfo
import com.tencent.devops.project.pojo.user.UserDeptDetail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProjectOrgPathTest {

    @Test
    fun shouldBuildFourLayerPathByOrganizationType() {
        val dept = deptInfo(id = "100", name = "研发部", typeId = "1", parentId = "200")
        val parents = listOf(
            deptInfo(id = "200", name = "研发中心", typeId = "7", parentId = "300"),
            deptInfo(id = "300", name = "技术线", typeId = "8", parentId = "400"),
            deptInfo(id = "400", name = "测试BG", typeId = "6", parentId = "0")
        )

        val path = ProjectOrgPath.fromDeptChain(dept, parents)!!

        assertEquals(400L, path.bgId)
        assertEquals("测试BG", path.bgName)
        assertEquals(300L, path.businessLineId)
        assertEquals("技术线", path.businessLineName)
        assertEquals(200L, path.centerId)
        assertEquals("研发中心", path.centerName)
        assertEquals(100L, path.deptId)
        assertEquals("研发部", path.deptName)
    }

    @Test
    fun shouldResolvePathByParentIdRegardlessOfParentOrder() {
        val dept = deptInfo(id = "100", name = "研发部", typeId = "1", parentId = "200")
        val parents = listOf(
            deptInfo(id = "400", name = "测试BG", typeId = "6", parentId = "0"),
            deptInfo(id = "300", name = "技术线", typeId = "8", parentId = "400"),
            deptInfo(id = "200", name = "研发中心", typeId = "7", parentId = "300")
        )

        val path = ProjectOrgPath.fromDeptChain(dept, parents)!!

        assertEquals(400L, path.bgId)
        assertEquals(300L, path.businessLineId)
        assertEquals(200L, path.centerId)
        assertEquals(100L, path.deptId)
    }

    @Test
    fun shouldTreatTrimmedNamesAsSameOrganization() {
        val left = path(deptName = "研发部", centerName = "研发中心")
        val right = path(deptName = " 研发部 ", centerName = "研发中心")

        assertTrue(left.sameOrganization(right))
    }

    @Test
    fun shouldDetectCrossBgAndRename() {
        val current = path(deptName = "研发部", centerName = "研发中心")

        assertFalse(current.sameOrganization(path(bgId = 2L, bgName = "其他BG", deptName = "研发部")))
        assertFalse(current.sameOrganization(path(deptName = "研发一部")))
        assertFalse(current.sameOrganization(path(centerName = "平台中心")))
    }

    @Test
    fun shouldNormalizeZeroIdAndBlankNameFromUserDept() {
        assertNull(ProjectOrgPath.fromUserDept(userDept(bgId = "0")))
        assertNull(ProjectOrgPath.fromUserDept(userDept(deptId = "0")))
        assertNull(ProjectOrgPath.fromUserDept(userDept(bgName = "")))

        val path = ProjectOrgPath.fromUserDept(userDept(centerId = "0", centerName = ""))!!
        assertNull(path.centerId)
        assertNull(path.centerName)
    }

    @Test
    fun shouldIdentifyLegacyCenterOnlyOrganization() {
        assertTrue(path().copy(deptId = null, deptName = null).isCenterOnly())
        assertFalse(path().isCenterOnly())
    }

    @Test
    fun shouldRejectIncompletePath() {
        val dept = deptInfo(id = "100", name = "研发部", typeId = "1", parentId = "200")
        val parents = listOf(
            deptInfo(id = "200", name = "研发中心", typeId = "7", parentId = "300")
        )

        assertNull(ProjectOrgPath.fromDeptChain(dept, parents))
    }

    @Test
    fun shouldResolveAncestorDepartmentWhenNodeItselfIsCenter() {
        val center = deptInfo(id = "200", name = "研发中心", typeId = "7", parentId = "100")
        val parents = listOf(
            deptInfo(id = "100", name = "研发部", typeId = "1", parentId = "300"),
            deptInfo(id = "300", name = "技术线", typeId = "8", parentId = "400"),
            deptInfo(id = "400", name = "测试BG", typeId = "6", parentId = "0")
        )

        val path = ProjectOrgPath.fromDeptChain(center, parents)!!

        assertEquals(400L, path.bgId)
        assertEquals(300L, path.businessLineId)
        assertEquals(100L, path.deptId)
        assertEquals("研发部", path.deptName)
        assertEquals(200L, path.centerId)
        assertEquals("研发中心", path.centerName)
    }

    @Test
    fun shouldResolveAncestorDepartmentWhenNodeItselfIsGroup() {
        val group = deptInfo(id = "500", name = "研发一组", typeId = "2", parentId = "100")
        val parents = listOf(
            deptInfo(id = "100", name = "研发部", typeId = "1", parentId = "300"),
            deptInfo(id = "300", name = "技术线", typeId = "8", parentId = "400"),
            deptInfo(id = "400", name = "测试BG", typeId = "6", parentId = "0")
        )

        val path = ProjectOrgPath.fromDeptChain(group, parents)!!

        assertEquals(100L, path.deptId)
        assertEquals("研发部", path.deptName)
        assertNull(path.centerId)
        assertNull(path.centerName)
    }

    private fun path(
        bgId: Long = 1L,
        bgName: String = "测试BG",
        deptName: String = "研发部",
        centerName: String = "研发中心"
    ): ProjectOrgPath {
        return ProjectOrgPath(
            bgId = bgId,
            bgName = bgName,
            businessLineId = 3L,
            businessLineName = "技术线",
            centerId = 2L,
            centerName = centerName,
            deptId = 100L,
            deptName = deptName
        )
    }

    private fun deptInfo(id: String, name: String, typeId: String, parentId: String): DeptInfo {
        return DeptInfo(
            typeId = typeId,
            leaderId = "0",
            name = name,
            level = "1",
            enabled = "true",
            parentId = parentId,
            id = id
        )
    }

    private fun userDept(
        bgId: String = "1",
        bgName: String = "测试BG",
        deptId: String = "100",
        centerId: String = "2",
        centerName: String = "研发中心"
    ): UserDeptDetail {
        return UserDeptDetail(
            bgName = bgName,
            bgId = bgId,
            businessLineName = "技术线",
            businessLineId = "3",
            deptName = "研发部",
            deptId = deptId,
            centerName = centerName,
            centerId = centerId,
            groupId = "4",
            groupName = "研发组"
        )
    }
}
