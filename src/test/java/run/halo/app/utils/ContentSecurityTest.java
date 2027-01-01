package run.halo.app.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import org.junit.jupiter.api.Test;
import run.halo.app.exception.ForbiddenException;
import run.halo.app.model.entity.Content;
import run.halo.app.model.entity.Post;
import run.halo.app.model.enums.PostStatus;
import run.halo.app.model.properties.PostProperties;
import run.halo.app.model.vo.PostDetailVO;
import run.halo.app.service.CategoryService;
import run.halo.app.service.ContentPatchLogService;
import run.halo.app.service.ContentService;
import run.halo.app.service.OptionService;
import run.halo.app.service.PostCategoryService;
import run.halo.app.service.PostCommentService;
import run.halo.app.service.PostMetaService;
import run.halo.app.service.PostTagService;
import run.halo.app.service.TagService;
import run.halo.app.service.assembler.PostRenderAssembler;

class ContentSecurityTest {

    @Test
    void postRenderAssemblerShouldSanitizeContentAndHidePassword() {
        ContentService contentService = mock(ContentService.class);
        OptionService optionService = mock(OptionService.class);
        PostTagService postTagService = mock(PostTagService.class);
        PostCategoryService postCategoryService = mock(PostCategoryService.class);
        PostMetaService postMetaService = mock(PostMetaService.class);
        PostCommentService postCommentService = mock(PostCommentService.class);
        TagService tagService = mock(TagService.class);
        CategoryService categoryService = mock(CategoryService.class);
        ContentPatchLogService patchLogService = mock(ContentPatchLogService.class);

        PostRenderAssembler assembler = new PostRenderAssembler(contentService, optionService,
            postTagService, postCategoryService, postMetaService, postCommentService, tagService,
            categoryService, patchLogService);

        Post post = new Post();
        post.setId(1);
        post.setTitle("hello");
        post.setSlug("hello");
        post.setStatus(PostStatus.PUBLISHED);
        post.setPassword("secret");
        post.setCreateTime(new java.util.Date());

        Content content = new Content();
        content.setId(1);
        content.setContent("<p>safe</p><script>alert(1)</script>");
        content.setOriginalContent("safe <script>alert(1)</script>");

        when(contentService.getById(1)).thenReturn(content);
        when(postTagService.listTagsBy(1)).thenReturn(Collections.emptyList());
        when(postCategoryService.listCategoriesBy(1)).thenReturn(Collections.emptyList());
        when(postMetaService.listBy(1)).thenReturn(Collections.emptyList());
        when(postCommentService.countByStatusAndPostId(any(), any())).thenReturn(0L);
        when(contentService.draftingInProgress(1)).thenReturn(false);
        when(optionService.isEnabledAbsolutePath()).thenReturn(false);
        when(optionService.getArchivesPrefix()).thenReturn("archives");
        when(optionService.getPathSuffix()).thenReturn("");
        when(optionService.getByPropertyOrDefault(PostProperties.SUMMARY_LENGTH,
            Integer.class, 150)).thenReturn(150);
        when(optionService.getPostPermalinkType())
            .thenReturn(run.halo.app.model.enums.PostPermalinkType.DEFAULT);

        PostDetailVO vo = assembler.convertToDetailVo(post);
        assertNull(vo.getPassword());
        assertFalse(vo.getContent().contains("<script"));
        assertTrue(vo.getContent().contains("safe"));
    }

    @Test
    void markdownUtilsShouldSanitizeRenderedHtml() {
        String html = MarkdownUtils.renderHtml("# title\n\n<script>alert(1)</script>\n\n"
            + "<img src=x onerror=alert(2)>");
        assertFalse(html.contains("<script"));
        assertFalse(html.toLowerCase().contains("onerror"));
        assertTrue(html.contains("title"));
    }

    @Test
    void checkDirectoryTraversalShouldRejectEscapes() {
        java.nio.file.Path root = java.nio.file.Paths.get("build/security-test-root");
        assertThrows(ForbiddenException.class,
            () -> FileUtils.checkDirectoryTraversal(root, root.resolve("a/../../outside")));
        assertThrows(ForbiddenException.class,
            () -> FileUtils.checkDirectoryTraversal(root, root.resolve("../../etc/passwd")));
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
            () -> FileUtils.checkDirectoryTraversal(root, root.resolve("a/b/c")));
    }
}
