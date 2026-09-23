package semo.back.service.feature.scrap.biz;

import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.PersonalScrap;
import semo.back.service.database.pub.entity.PersonalScrapFolder;
import semo.back.service.database.pub.repository.PersonalScrapRepository;
import semo.back.service.database.pub.repository.PersonalScrapFolderRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.database.pub.repository.ScrapSourceRepository;
import semo.back.service.feature.publiccontent.biz.PublicContentSource;
import semo.back.service.feature.scrap.vo.ScrapContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ScrapService {
    private final ProfileUserRepository profiles;
    private final PersonalScrapRepository scraps;
    private final PersonalScrapFolderRepository folders;
    private final ScrapSourceRepository sources;

    private static final Set<String> MANUAL = Set.of("PLACE", "LINK");

    public List<Folder> folders(String userKey) {
        return folders.findByProfileIdOrderByFolderIdAsc(owner(userKey, false)).stream()
                .map(this::folder)
                .toList();
    }

    public Page list(String userKey, Long folderId, int page) {
        Long owner = owner(userKey, false);

        if (page < 0 || page > 1000 || folderId != null && folderId < 0) {
            invalid("보관함 조회 조건을 확인해주세요.");
        }

        if (folderId != null && folderId > 0) {
            requireFolder(owner, folderId);
        }

        var rows = scraps.list(owner, folderId, PageRequest.of(page, 20));

        return new Page(
                rows.getContent().stream().map(row -> item(row, userKey)).toList(),
                page,
                rows.hasNext());
    }

    public Item lookup(String userKey, Long clubId, String kind, Long resourceId) {
        Long owner = owner(userKey, false);

        validateSource(kind, clubId, resourceId);

        return scraps.findByProfileIdAndClubIdAndKindAndResourceId(owner, clubId, kind, resourceId)
                .map(row -> item(row, userKey))
                .orElse(null);
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public Folder saveFolder(String userKey, Long folderId, FolderInput input) {
        Long owner = owner(userKey, true);
        String name = text(input.name(), 40).replaceAll("\\s+", " ");

        if (name.isBlank() || name.codePoints().anyMatch(Character::isISOControl)) {
            invalid("폴더 이름은 1~40자로 입력해주세요.");
        }

        if (folders.existsByProfileIdAndNameIgnoreCaseAndFolderIdNot(
                owner, name, folderId == null ? 0L : folderId)) {
            throw new SemoException.ConflictException("같은 이름의 폴더가 있습니다.");
        }

        PersonalScrapFolder row;

        if (folderId == null) {
            if (folders.countByProfileId(owner) >= 30) {
                invalid("폴더는 최대 30개까지 만들 수 있습니다.");
            }

            row = PersonalScrapFolder.builder().profileId(owner).name(name).build();
        } else {
            row = requireFolder(owner, folderId);

            revision(row.getRevision(), input.revision());

            row.setName(name);
            row.setRevision(row.getRevision() + 1);
        }

        return folder(folders.saveAndFlush(row));
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public void deleteFolder(String userKey, Long folderId, Long revision) {
        Long owner = owner(userKey, true);
        var row = requireFolder(owner, folderId);

        revision(row.getRevision(), revision);

        scraps.unfile(owner, folderId);
        folders.delete(row);
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public Item create(String userKey, Create input) {
        Long owner = owner(userKey, true);

        try {
            if (!UUID.fromString(input.requestKey()).toString().equals(input.requestKey())) {
                invalid("저장 요청을 다시 시작해주세요.");
            }
        } catch (IllegalArgumentException error) {
            invalid("저장 요청을 다시 시작해주세요.");
        }

        String kind = input.kind();
        boolean manual = MANUAL.contains(kind);
        String title = manual ? text(input.title(), 200) : "";
        String address = manual ? text(input.address(), 500) : "";
        String url = manual ? safeUrl(input.url()) : "";
        String note = text(input.note(), 3000);

        if (manual) {
            if (input.clubId() != null
                    || input.resourceId() != null
                    || title.isBlank()
                    || "LINK".equals(kind) && url.isBlank()) {
                invalid("이름과 링크 정보를 확인해주세요.");
            }
        } else {
            validateSource(kind, input.clubId(), input.resourceId());
        }

        var retry = scraps.findByProfileIdAndRequestKey(owner, input.requestKey());

        if (retry.isPresent()) {
            var old = retry.get();

            if (!Objects.equals(old.getKind(), kind)
                    || !Objects.equals(old.getClubId(), input.clubId())
                    || !Objects.equals(old.getResourceId(), input.resourceId())
                    || !Objects.equals(old.getFolderId(), input.folderId())
                    || !old.getNote().equals(note)
                    || !old.getTitle().equals(title)
                    || !old.getAddress().equals(address)
                    || !old.getUrl().equals(url)) {
                throw new SemoException.ConflictException("이미 처리된 요청의 내용이 다릅니다. 보관함을 다시 확인해주세요.");
            }

            return item(old, userKey);
        }

        if (!manual) {
            requireSource(owner, input.clubId(), kind, input.resourceId());

            var existing =
                    scraps.findByProfileIdAndClubIdAndKindAndResourceId(
                            owner, input.clubId(), kind, input.resourceId());

            if (existing.isPresent()) {
                return item(existing.get(), userKey);
            }
        }

        if (input.folderId() != null) {
            requireFolder(owner, input.folderId());
        }

        if (scraps.countByProfileId(owner) >= 1000) {
            invalid("스크랩은 최대 1,000개까지 보관할 수 있습니다.");
        }

        var row =
                PersonalScrap.builder()
                        .profileId(owner)
                        .folderId(input.folderId())
                        .clubId(input.clubId())
                        .kind(kind)
                        .resourceId(input.resourceId())
                        .title(title)
                        .address(address)
                        .url(url)
                        .note(note)
                        .requestKey(input.requestKey())
                        .build();

        return item(scraps.saveAndFlush(row), userKey);
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public Item edit(String userKey, Long scrapId, Edit input) {
        Long owner = owner(userKey, true);
        var row = requireScrap(owner, scrapId);

        revision(row.getRevision(), input.revision());

        if (input.folderId() != null) {
            requireFolder(owner, input.folderId());
        }

        row.setFolderId(input.folderId());
        row.setNote(text(input.note(), 3000));

        if (MANUAL.contains(row.getKind())) {
            String title = text(input.title(), 200), url = safeUrl(input.url());

            if (title.isBlank() || "LINK".equals(row.getKind()) && url.isBlank()) {
                invalid("이름과 링크를 입력해주세요.");
            }

            row.setTitle(title);
            row.setAddress(text(input.address(), 500));
            row.setUrl(url);
        }

        row.setRevision(row.getRevision() + 1);

        return item(scraps.saveAndFlush(row), userKey);
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public void delete(String userKey, Long scrapId, Long revision) {
        var row = requireScrap(owner(userKey, true), scrapId);

        revision(row.getRevision(), revision);

        scraps.delete(row);
    }

    private Item item(PersonalScrap row, String userKey) {
        Source source = null;

        if (MANUAL.contains(row.getKind())) {
            source =
                    new Source(
                            row.getTitle(),
                            row.getUrl(),
                            null,
                            "PLACE".equals(row.getKind()) ? "장소" : "링크");
        } else {
            try {
                source =
                        requireSource(
                                row.getProfileId(),
                                row.getClubId(),
                                row.getKind(),
                                row.getResourceId());
            } catch (SemoException error) {
                if (error.getStatus() != 403 && error.getStatus() != 404) {
                    throw error;
                }
            }
        }

        return new Item(
                row.getScrapId(),
                row.getFolderId(),
                row.getClubId(),
                source == null ? null : source.clubName(),
                row.getKind(),
                source == null ? "원본 확인 필요" : source.label(),
                row.getResourceId(),
                source == null ? "원본을 볼 수 없는 기록" : source.title(),
                row.getAddress(),
                source == null ? null : source.href(),
                row.getNote(),
                source != null,
                row.getRevision(),
                row.getCreateDate());
    }

    private Source requireSource(Long profileId, Long clubId, String kind, Long id) {
        String clubName =
                sources.accessibleClubName(profileId, clubId, kind).orElseThrow(() -> notFound());

        if ("NOTICE".equals(kind) || "SCHEDULE_MANAGE".equals(kind)) {
            String title = sources.basicTitle(clubId, kind, id).orElseThrow(() -> notFound());

            return new Source(
                    title,
                    "/clubs/" + clubId + ("NOTICE".equals(kind) ? "/board/" : "/schedule/") + id,
                    clubName,
                    "NOTICE".equals(kind) ? "공지" : "일정");
        }

        var source =
                PublicContentSource.ALL.stream()
                        .filter(s -> s.key().equals(kind))
                        .findFirst()
                        .orElseThrow(() -> notFound());
        String title = sources.title(clubId, source, id).orElseThrow(() -> notFound());

        return new Source(
                title,
                "/clubs/" + clubId + "/more/" + source.route().replace("{id}", id.toString()),
                clubName,
                source.label());
    }

    private void validateSource(String kind, Long clubId, Long resourceId) {
        if (clubId == null
                || clubId <= 0
                || resourceId == null
                || resourceId <= 0
                || kind == null
                || !("NOTICE".equals(kind)
                        || "SCHEDULE_MANAGE".equals(kind)
                        || PublicContentSource.ALL.stream().anyMatch(s -> s.key().equals(kind)))) {
            invalid("저장할 기록을 확인해주세요.");
        }
    }

    private Long owner(String userKey, boolean write) {
        if (userKey == null || userKey.isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return (write ? profiles.findForUpdateByUserKey(userKey) : profiles.findByUserKey(userKey))
                .orElseThrow(() -> new SemoException.UnauthorizedException("프로필을 확인해주세요."))
                .getProfileId();
    }

    private PersonalScrapFolder requireFolder(Long owner, Long id) {
        return folders.findByFolderIdAndProfileId(id, owner).orElseThrow(() -> notFound());
    }

    private PersonalScrap requireScrap(Long owner, Long id) {
        return scraps.findByScrapIdAndProfileId(id, owner).orElseThrow(() -> notFound());
    }

    private Folder folder(PersonalScrapFolder row) {
        return new Folder(row.getFolderId(), row.getName(), row.getRevision());
    }

    private void revision(long actual, Long expected) {
        if (expected == null || actual != expected) {
            throw new SemoException.ConflictException("다른 창에서 변경되었습니다. 닫고 다시 열어 최신 내용을 확인해주세요.");
        }
    }

    private String text(String value, int max) {
        String result = value == null ? "" : value.strip();

        if (result.length() > max) {
            invalid("입력한 내용이 너무 깁니다.");
        }

        return result;
    }

    private String safeUrl(String raw) {
        String value = text(raw, 2000);

        if (value.isEmpty()) {
            return value;
        }

        try {
            URI uri = URI.create(value);

            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getUserInfo() != null
                    || value.contains("\\")) {
                invalid("링크는 계정 정보가 없는 HTTPS 주소로 입력해주세요.");
            }
        } catch (IllegalArgumentException error) {
            invalid("올바른 HTTPS 주소를 입력해주세요.");
        }

        return value;
    }

    private void invalid(String message) {
        throw new SemoException.ValidationException(message);
    }

    private SemoException.ResourceNotFoundException notFound() {
        return new SemoException.ResourceNotFoundException("Scrap", "resource", "unavailable");
    }
}
