package semo.back.service.feature.album.act;

import auth.common.core.context.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.feature.album.biz.ClubAlbumService;
import semo.back.service.feature.album.vo.AlbumDtos.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}")
public class ClubAlbumController {
    private final ClubAlbumService service;

    @GetMapping("/more/albums")
    public ResponseDataDTO<Home> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Long sourceNoticeId) {
        return ResponseDataDTO.of(
                service.list(clubId, user.getUserKey(), false, query, page, sourceNoticeId),
                "앨범을 조회했습니다.");
    }

    @GetMapping("/more/albums/{id}")
    public ResponseDataDTO<Detail> userDetail(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @RequestParam(defaultValue = "ALL") String scope,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.detail(clubId, user.getUserKey(), id, false, scope, page), "앨범을 조회했습니다.");
    }

    @PostMapping("/more/albums/{id}/photos")
    public ResponseDataDTO<Saved> userPhoto(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody PhotoInput input) {
        return ResponseDataDTO.of(
                service.addPhoto(clubId, user.getUserKey(), id, false, input), "사진을 추가했습니다.");
    }

    @PostMapping("/more/albums/{id}/photos/{photoId}/actions/{action}")
    public ResponseDataDTO<Saved> userPhotoAction(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @PathVariable Long photoId,
            @PathVariable String action,
            @Valid @RequestBody Command input) {
        return ResponseDataDTO.of(
                service.photoAction(clubId, user.getUserKey(), id, photoId, false, action, input),
                "사진 상태를 변경했습니다.");
    }

    @GetMapping("/admin/more/albums")
    public ResponseDataDTO<Home> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Long sourceNoticeId) {
        return ResponseDataDTO.of(
                service.list(clubId, user.getUserKey(), true, query, page, sourceNoticeId),
                "앨범을 조회했습니다.");
    }

    @GetMapping("/admin/more/albums/{id}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @RequestParam(defaultValue = "ALL") String scope,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.detail(clubId, user.getUserKey(), id, true, scope, page), "앨범을 조회했습니다.");
    }

    @PostMapping("/admin/more/albums/{id}/photos")
    public ResponseDataDTO<Saved> adminPhoto(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody PhotoInput input) {
        return ResponseDataDTO.of(
                service.addPhoto(clubId, user.getUserKey(), id, true, input), "사진을 추가했습니다.");
    }

    @PostMapping("/admin/more/albums/{id}/photos/{photoId}/actions/{action}")
    public ResponseDataDTO<Saved> adminPhotoAction(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @PathVariable Long photoId,
            @PathVariable String action,
            @Valid @RequestBody Command input) {
        return ResponseDataDTO.of(
                service.photoAction(clubId, user.getUserKey(), id, photoId, true, action, input),
                "사진 상태를 변경했습니다.");
    }

    @GetMapping("/more/albums/sources")
    public ResponseDataDTO<Page<Source>> sources(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "false") boolean includeWithoutPhoto) {
        return ResponseDataDTO.of(
                service.sources(clubId, user.getUserKey(), query, page, includeWithoutPhoto),
                "원본 사진을 조회했습니다.");
    }

    @PostMapping("/admin/more/albums")
    public ResponseDataDTO<Saved> create(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody Input input) {
        return ResponseDataDTO.of(
                service.save(clubId, user.getUserKey(), null, input), "앨범을 저장했습니다.");
    }

    @PutMapping("/admin/more/albums/{id}")
    public ResponseDataDTO<Saved> edit(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @Valid @RequestBody Input input) {
        return ResponseDataDTO.of(
                service.save(clubId, user.getUserKey(), id, input), "앨범을 저장했습니다.");
    }

    @PostMapping("/admin/more/albums/{id}/actions/{action}")
    public ResponseDataDTO<Saved> action(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody Command input) {
        return ResponseDataDTO.of(
                service.albumAction(clubId, user.getUserKey(), id, action, input), "앨범을 변경했습니다.");
    }

    @GetMapping("/admin/more/albums/{id}/history")
    public ResponseDataDTO<Page<Audit>> history(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.history(clubId, user.getUserKey(), id, page), "운영 기록을 조회했습니다.");
    }

    @GetMapping("/more/albums/{id}/photos/{photoId}")
    public ResponseDataDTO<Photo> photo(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long id,
            @PathVariable Long photoId) {
        return ResponseDataDTO.of(
                service.photoDetail(clubId, user.getUserKey(), id, photoId, false), "사진을 조회했습니다.");
    }

    @GetMapping("/admin/more/albums/sources")
    public ResponseDataDTO<Page<Source>> adminSources(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "false") boolean includeWithoutPhoto) {
        return ResponseDataDTO.of(
                service.sources(clubId, user.getUserKey(), query, page, includeWithoutPhoto, true),
                "원본 사진을 조회했습니다.");
    }
}
