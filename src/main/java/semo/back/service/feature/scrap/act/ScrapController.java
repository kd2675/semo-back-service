package semo.back.service.feature.scrap.act;

import java.util.List;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.scrap.biz.ScrapService;
import semo.back.service.feature.scrap.vo.ScrapContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/profile/scraps")
public class ScrapController {
    private final ScrapService service;

    @GetMapping
    public ResponseDataDTO<Page> list(
            UserContext context,
            @RequestParam(required = false) Long folderId,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(service.list(key(context), folderId, page), "개인 스크랩 조회 성공");
    }

    @GetMapping("/lookup")
    public ResponseDataDTO<Lookup> lookup(
            UserContext context,
            @RequestParam Long clubId,
            @RequestParam String kind,
            @RequestParam Long resourceId) {
        return ResponseDataDTO.of(
                new Lookup(service.lookup(key(context), clubId, kind, resourceId)), "스크랩 확인 성공");
    }

    @PostMapping
    public ResponseDataDTO<Item> create(UserContext context, @Valid @RequestBody Create input) {
        return ResponseDataDTO.of(service.create(key(context), input), "스크랩 저장 성공");
    }

    @PutMapping("/{scrapId}")
    public ResponseDataDTO<Item> edit(
            UserContext context, @PathVariable Long scrapId, @Valid @RequestBody Edit input) {
        return ResponseDataDTO.of(service.edit(key(context), scrapId, input), "스크랩 수정 성공");
    }

    @DeleteMapping("/{scrapId}")
    public ResponseDataDTO<Boolean> delete(
            UserContext context, @PathVariable Long scrapId, @RequestParam Long revision) {
        service.delete(key(context), scrapId, revision);

        return ResponseDataDTO.of(true, "스크랩 삭제 성공");
    }

    @GetMapping("/folders")
    public ResponseDataDTO<List<Folder>> folders(UserContext context) {
        return ResponseDataDTO.of(service.folders(key(context)), "개인 폴더 조회 성공");
    }

    @PostMapping("/folders")
    public ResponseDataDTO<Folder> createFolder(
            UserContext context, @Valid @RequestBody FolderInput input) {
        return ResponseDataDTO.of(service.saveFolder(key(context), null, input), "폴더 생성 성공");
    }

    @PutMapping("/folders/{folderId}")
    public ResponseDataDTO<Folder> editFolder(
            UserContext context,
            @PathVariable Long folderId,
            @Valid @RequestBody FolderInput input) {
        return ResponseDataDTO.of(service.saveFolder(key(context), folderId, input), "폴더 수정 성공");
    }

    @DeleteMapping("/folders/{folderId}")
    public ResponseDataDTO<Boolean> deleteFolder(
            UserContext context, @PathVariable Long folderId, @RequestParam Long revision) {
        service.deleteFolder(key(context), folderId, revision);

        return ResponseDataDTO.of(true, "폴더 삭제 성공");
    }

    private String key(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
