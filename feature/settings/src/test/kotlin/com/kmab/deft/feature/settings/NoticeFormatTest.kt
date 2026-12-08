package com.kmab.deft.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeFormatTest {
    @Test fun wrappedParagraphIsJoinedSoItCanReflow() {
        val blocks =
            formatNotice(
                """
                ISC License

                Permission to use, copy, modify, and/or distribute this software for any
                purpose with or without fee is hereby granted, provided that the above
                copyright notice and this permission notice appear in all copies.
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.Heading("ISC License", title = true),
                NoticeBlock.Paragraph(
                    "Permission to use, copy, modify, and/or distribute this software for any purpose with or " +
                        "without fee is hereby granted, provided that the above copyright notice and this " +
                        "permission notice appear in all copies.",
                ),
            ),
            blocks,
        )
    }

    @Test fun deliberateLineBreaksSuchAsAddressesAreKept() {
        val blocks =
            formatNotice(
                """
                Widget notice

                This program is distributed in the hope that it will be useful, but WITHOUT
                ANY WARRANTY; without even the implied warranty of MERCHANTABILITY.

                Free Software Foundation, Inc.
                51 Franklin Street, Fifth Floor
                Boston, MA 02110-1301 USA
                """.trimIndent(),
            )
        assertEquals(
            NoticeBlock.Paragraph(
                "This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; " +
                    "without even the implied warranty of MERCHANTABILITY.",
            ),
            blocks[1],
        )
        assertEquals(
            NoticeBlock.Paragraph(
                "Free Software Foundation, Inc.\n51 Franklin Street, Fifth Floor\nBoston, MA 02110-1301 USA",
            ),
            blocks[2],
        )
    }

    @Test fun urlsStayOnTheirOwnLineAsText() {
        val blocks =
            formatNotice(
                """
                Widget notice

                This license is copied below, and is also available with a FAQ at:
                http://scripts.sil.org/OFL
                """.trimIndent(),
            )
        assertEquals(
            NoticeBlock.Paragraph(
                "This license is copied below, and is also available with a FAQ at:\nhttp://scripts.sil.org/OFL",
            ),
            blocks[1],
        )
    }

    @Test fun numberedLetteredAndBulletedListsKeepTheirMarkers() {
        val blocks =
            formatNotice(
                """
                Widget notice

                1) Neither the Font Software nor any of its individual components,
                in Original or Modified Versions, may be sold by itself.

                2) Original or Modified Versions of the Font Software may be bundled.

                   (a) You must give any other recipients of the Work or
                       Derivative Works a copy of this License; and

                * Redistributions of source code must retain the above copyright
                  notice, this list of conditions and the following disclaimer.
                - Redistributions in binary form must reproduce the notice.
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.ListItem(
                    "1)",
                    "Neither the Font Software nor any of its individual components, in Original or Modified " +
                        "Versions, may be sold by itself.",
                ),
                NoticeBlock.ListItem("2)", "Original or Modified Versions of the Font Software may be bundled."),
                NoticeBlock.ListItem(
                    "(a)",
                    "You must give any other recipients of the Work or Derivative Works a copy of this License; and",
                ),
                NoticeBlock.ListItem(
                    "*",
                    "Redistributions of source code must retain the above copyright notice, this list of " +
                        "conditions and the following disclaimer.",
                ),
                NoticeBlock.ListItem("-", "Redistributions in binary form must reproduce the notice."),
            ),
            blocks.drop(1),
        )
    }

    @Test fun headingsAreFoundByPositionCapitalsUnderlinesAndMarkdown() {
        val blocks =
            formatNotice(
                """
                Copyright 2017 The Literata Project Authors (https://github.com/googlefonts/literata)

                -----------------------------------------------------------
                SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007
                -----------------------------------------------------------

                PREAMBLE
                The goals of the Open Font License (OFL) are to stimulate worldwide
                development of collaborative font projects.

                Why two licenses?
                =================

                ## Trademarks

                END OF TERMS AND CONDITIONS
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.Copyright(
                    "Copyright 2017 The Literata Project Authors (https://github.com/googlefonts/literata)",
                ),
                NoticeBlock.Heading("SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007"),
                NoticeBlock.Heading("PREAMBLE"),
                NoticeBlock.Paragraph(
                    "The goals of the Open Font License (OFL) are to stimulate worldwide development of " +
                        "collaborative font projects.",
                ),
                NoticeBlock.Heading("Why two licenses?"),
                NoticeBlock.Heading("Trademarks"),
                NoticeBlock.Heading("END OF TERMS AND CONDITIONS"),
            ),
            blocks,
        )
    }

    @Test fun capitalDisclaimerIsAParagraphNotAHeading() {
        val blocks =
            formatNotice(
                """
                Widget notice

                DISCLAIMER
                THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
                EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO ANY WARRANTIES OF
                MERCHANTABILITY.

                THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
                WITH REGARD TO THIS SOFTWARE.
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.Heading("DISCLAIMER"),
                NoticeBlock.Paragraph(
                    "THE FONT SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, " +
                        "INCLUDING BUT NOT LIMITED TO ANY WARRANTIES OF MERCHANTABILITY.",
                ),
                NoticeBlock.Paragraph(
                    "THE SOFTWARE IS PROVIDED \"AS IS\" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO " +
                        "THIS SOFTWARE.",
                ),
            ),
            blocks.drop(1),
        )
    }

    @Test fun copyrightLinesAreSetApartAndClausesAreNotMistakenForThem() {
        val blocks =
            formatNotice(
                """
                The MIT License

                Copyright (c) 2009-2026 Jonathan Hedley <https://jsoup.org/>
                Copyright © 2015 Example Authors,
                with Reserved Font Name Example.

                "Font Software" refers to the set of files released by the
                Copyright Holder(s) under this license and clearly marked as such.

                (c) You must retain, in the Source form of any Derivative Works
                    that You distribute, all copyright notices.
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.Heading("The MIT License", title = true),
                NoticeBlock.Copyright("Copyright (c) 2009-2026 Jonathan Hedley <https://jsoup.org/>"),
                NoticeBlock.Copyright("Copyright © 2015 Example Authors, with Reserved Font Name Example."),
                NoticeBlock.Paragraph(
                    "\"Font Software\" refers to the set of files released by the Copyright Holder(s) under this " +
                        "license and clearly marked as such.",
                ),
                NoticeBlock.ListItem(
                    "(c)",
                    "You must retain, in the Source form of any Derivative Works that You distribute, all " +
                        "copyright notices.",
                ),
            ),
            blocks,
        )
    }

    @Test fun sourceCommentMarkersAreRemoved() {
        val blocks =
            formatNotice(
                """
                Widget notice

                // Copyright 2014 The PDFium Authors
                //
                // Redistribution and use in source and binary forms, with or without
                // modification, are permitted provided that the following conditions are
                // met:
                //
                //    * Redistributions of source code must retain the above copyright
                // notice, this list of conditions and the following disclaimer.

                /* ***** BEGIN LICENSE BLOCK *****
                 * Version: MPL 1.1/GPL 2.0/LGPL 2.1
                 *
                 * The Original Code is Mozilla Universal charset detector code.
                 *
                 * ***** END LICENSE BLOCK ***** */
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.Copyright("Copyright 2014 The PDFium Authors"),
                NoticeBlock.Paragraph(
                    "Redistribution and use in source and binary forms, with or without modification, are " +
                        "permitted provided that the following conditions are met:",
                ),
                NoticeBlock.ListItem(
                    "*",
                    "Redistributions of source code must retain the above copyright notice, this list of " +
                        "conditions and the following disclaimer.",
                ),
                NoticeBlock.Heading("BEGIN LICENSE BLOCK"),
                NoticeBlock.Paragraph("Version: MPL 1.1/GPL 2.0/LGPL 2.1"),
                NoticeBlock.Paragraph("The Original Code is Mozilla Universal charset detector code."),
                NoticeBlock.Heading("END LICENSE BLOCK"),
            ),
            blocks.drop(1),
        )
    }

    @Test fun centredAndIndentedLinesKeepTheirShape() {
        val text =
            listOf(
                "",
                "                                 Apache License",
                "                           Version 2.0, January 2004",
                "                        http://www.apache.org/licenses/",
                "",
                "   TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION",
                "",
                "   You may obtain a copy of the License at",
                "",
                "       http://www.apache.org/licenses/LICENSE-2.0",
                "",
                "   ---",
                "",
            ).joinToString("\r\n")
        assertEquals(
            listOf(
                NoticeBlock.Heading("Apache License", title = true),
                NoticeBlock.Paragraph("Version 2.0, January 2004\nhttp://www.apache.org/licenses/"),
                NoticeBlock.Heading("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"),
                NoticeBlock.Paragraph("You may obtain a copy of the License at"),
                NoticeBlock.Paragraph("http://www.apache.org/licenses/LICENSE-2.0", indented = true),
                NoticeBlock.Rule,
            ),
            formatNotice(text),
        )
    }

    @Test fun markersCarriedToALineStartByWrappingStayInTheSentence() {
        val blocks =
            formatNotice(
                """
                Widget notice

                We protect your rights with two steps: (1) copyright the software, and
                (2) offer you this license which gives you legal permission to copy,
                distribute and/or modify the software.

                Permission is granted subject to the following conditions:
                1) The notice is kept.
                2) The name is not used.
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.Paragraph(
                    "We protect your rights with two steps: (1) copyright the software, and (2) offer you this " +
                        "license which gives you legal permission to copy, distribute and/or modify the software.",
                ),
                NoticeBlock.Paragraph("Permission is granted subject to the following conditions:"),
                NoticeBlock.ListItem("1)", "The notice is kept."),
                NoticeBlock.ListItem("2)", "The name is not used."),
            ),
            blocks.drop(1),
        )
    }

    @Test fun boxedSourceHeaderLosesItsFrame() {
        val blocks =
            formatNotice(
                """
                Widget notice

                //C- -------------------------------------------------------------------
                //C- DjVuLibre-3.5
                //C- Copyright (c) 2002  Leon Bottou and Yann Le Cun.
                //C-
                //C-  ------------------------------------------------------------------
                //C- | The LIZARDTECH ORIGINAL CODE is provided "AS IS" WITHOUT WARRANTY
                //C- | OF ANY KIND, EITHER EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED
                //C- | TO ANY WARRANTY OF MERCHANTABILITY.
                //C- +------------------------------------------------------------------
                """.trimIndent(),
            )
        assertEquals(
            listOf(
                NoticeBlock.Paragraph("DjVuLibre-3.5"),
                NoticeBlock.Copyright("Copyright (c) 2002  Leon Bottou and Yann Le Cun."),
                NoticeBlock.Paragraph(
                    "The LIZARDTECH ORIGINAL CODE is provided \"AS IS\" WITHOUT WARRANTY OF ANY KIND, EITHER " +
                        "EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO ANY WARRANTY OF MERCHANTABILITY.",
                ),
            ),
            blocks.drop(1),
        )
    }

    @Test fun veryLongTextIsSplitIntoBlocksOfBoundedLength() {
        val words = (1..6000).joinToString(" ") { "word$it" }
        val blocks = formatNotice("Widget notice\n\n$words\n\n1. $words")
        assertTrue(blocks.size > 20)
        blocks.forEach { block ->
            val text =
                when (block) {
                    is NoticeBlock.Paragraph -> block.text
                    is NoticeBlock.ListItem -> block.text
                    is NoticeBlock.Heading -> block.text
                    is NoticeBlock.Copyright -> block.text
                    NoticeBlock.Rule -> ""
                }
            assertTrue(text.length <= MAX_BLOCK_CHARS)
        }
        val paragraphs = blocks.filterIsInstance<NoticeBlock.Paragraph>()
        assertEquals(words, paragraphs.joinToString(" ") { it.text })
        val items = blocks.filterIsInstance<NoticeBlock.ListItem>()
        assertEquals(listOf("1."), items.map { it.marker }.filter { it.isNotEmpty() })
        assertEquals(words, items.joinToString(" ") { it.text })
    }

    @Test fun emptyTextHasNoBlocks() {
        assertEquals(emptyList<NoticeBlock>(), formatNotice(""))
        assertEquals(emptyList<NoticeBlock>(), formatNotice(" \n\n\t\n"))
    }
}
