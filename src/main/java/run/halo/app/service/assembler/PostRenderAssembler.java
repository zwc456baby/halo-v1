package run.halo.app.service.assembler;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;
import run.halo.app.model.dto.CategoryDTO;
import run.halo.app.model.dto.post.BasePostSimpleDTO;
import run.halo.app.model.entity.Content;
import run.halo.app.model.entity.Content.PatchedContent;
import run.halo.app.model.entity.Post;
import run.halo.app.model.vo.PostDetailVO;
import run.halo.app.model.vo.PostListVO;
import run.halo.app.service.CategoryService;
import run.halo.app.service.ContentPatchLogService;
import run.halo.app.service.ContentService;
import run.halo.app.service.OptionService;
import run.halo.app.service.PostCategoryService;
import run.halo.app.service.PostCommentService;
import run.halo.app.service.PostMetaService;
import run.halo.app.service.PostTagService;
import run.halo.app.service.TagService;

/**
 * Post assembler for theme render.
 *
 * @author guqing
 * @date 2022-03-01
 */
@Component
public class PostRenderAssembler extends PostAssembler {

    private final ContentService contentService;
    private final ContentPatchLogService contentPatchLogService;

    public PostRenderAssembler(ContentService contentService,
        OptionService optionService,
        PostTagService postTagService,
        PostCategoryService postCategoryService,
        PostMetaService postMetaService,
        PostCommentService postCommentService,
        TagService tagService,
        CategoryService categoryService,
        ContentPatchLogService contentPatchLogService) {
        super(contentService, optionService, postTagService, postCategoryService, postMetaService,
            postCommentService, tagService, categoryService);
        this.contentService = contentService;
        this.contentPatchLogService = contentPatchLogService;
    }

    @Override
    public Page<PostDetailVO> convertToDetailVo(Page<Post> postPage) {
        // Populate post content
        postPage.getContent().forEach(post -> {
            Content postContent = contentService.getById(post.getId());
            post.setContent(Content.PatchedContent.of(postContent));
        });
        Page<PostDetailVO> result = postPage.map(this::convertToDetailVo);
        result.forEach(PostRenderAssembler::clearSensitiveFields);
        return result;
    }

    @Override
    public PostDetailVO convertToDetailVo(Post post) {
        post.setContent(PatchedContent.of(contentService.getById(post.getId())));
        PostDetailVO result = super.convertToDetailVo(post);
        clearSensitiveFields(result);
        return result;
    }

    @Override
    public Page<PostListVO> convertToListVo(Page<Post> postPage) {
        Page<PostListVO> result = super.convertToListVo(postPage);
        result.forEach(PostRenderAssembler::clearSensitiveFields);
        return result;
    }

    @Override
    public List<PostListVO> convertToListVo(List<Post> posts) {
        List<PostListVO> result = super.convertToListVo(posts);
        result.forEach(PostRenderAssembler::clearSensitiveFields);
        return result;
    }

    /**
     * Gets for preview.
     *
     * @param post post
     * @return post detail with latest patched content.
     */
    public PostDetailVO convertToPreviewDetailVo(Post post) {
        post.setContent(getLatestContentBy(post.getId()));
        PostDetailVO result = super.convertToDetailVo(post);
        clearSensitiveFields(result);
        return result;
    }

    private PatchedContent getLatestContentBy(Integer postId) {
        Content postContent = contentService.getById(postId);
        // Use the head pointer stored in the post content.
        return contentPatchLogService.getPatchedContentById(postContent.getHeadPatchLogId());
    }

    private static void clearSensitiveFields(BasePostSimpleDTO dto) {
        if (dto == null) {
            return;
        }
        dto.setPassword(null);
        if (dto instanceof PostListVO) {
            List<CategoryDTO> categories = ((PostListVO) dto).getCategories();
            if (categories != null) {
                categories.forEach(category -> category.setPassword(null));
            }
        }
        if (dto instanceof PostDetailVO) {
            List<CategoryDTO> categories = ((PostDetailVO) dto).getCategories();
            if (categories != null) {
                categories.forEach(category -> category.setPassword(null));
            }
        }
    }
}
