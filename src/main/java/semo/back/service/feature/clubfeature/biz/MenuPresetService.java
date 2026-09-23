package semo.back.service.feature.clubfeature.biz;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.FeatureCatalog;
import semo.back.service.database.pub.entity.MenuPreset;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.database.pub.repository.MenuPresetRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.clubfeature.vo.CreateMenuPresetRequest;
import semo.back.service.feature.clubfeature.vo.MenuPresetResponse;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class MenuPresetService {
    private static final int MAX_PRESETS = 20;

    private final ProfileUserRepository profileUserRepository;
    private final MenuPresetRepository menuPresetRepository;
    private final FeatureCatalogRepository featureCatalogRepository;

    /**
     * 인증 계정에 속한 개인 메뉴 프리셋을 조회한다.
     *
     * 처리 규칙: 소유 계정은 userKey로 조회하여 다른 계정의 ID를 조회 조건으로 받지 않는다.
     */
    public List<MenuPresetResponse> getPresets(String userKey) {
        return menuPresetRepository
                .findByProfileIdOrderByMenuPresetIdDesc(
                        requireProfile(userKey, false).getProfileId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * 모임 기능을 변경하지 않고 개인 메뉴 구성 스냅샷을 저장한다.
     *
     * 처리 규칙: 현재 인증 계정의 소유 범위에서 이름과 기능 구성을 검증한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public MenuPresetResponse createPreset(String userKey, CreateMenuPresetRequest request) {
        ProfileUser profile = requireProfile(userKey, true);

        if (request == null || request.name() == null) {
            throw new SemoException.ValidationException("프리셋 이름을 입력해주세요.");
        }

        String name = request.name().strip().replaceAll("\\s+", " ");

        if (name.isBlank()
                || name.length() > 40
                || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new SemoException.ValidationException("프리셋 이름은 1~40자로 입력해주세요.");
        }

        List<String> keys = normalizeFeatureKeys(request.featureKeys());

        if (menuPresetRepository.existsByProfileIdAndNameIgnoreCase(profile.getProfileId(), name)) {
            throw new SemoException.ConflictException("같은 이름의 내 프리셋이 있습니다. 다른 이름을 입력해주세요.");
        }
        if (menuPresetRepository.countByProfileId(profile.getProfileId()) >= MAX_PRESETS) {
            throw new SemoException.ConflictException(
                    "내 프리셋은 최대 20개까지 저장할 수 있습니다. 사용하지 않는 프리셋을 삭제해주세요.");
        }

        try {
            return toResponse(
                    menuPresetRepository.saveAndFlush(
                            MenuPreset.builder()
                                    .profileId(profile.getProfileId())
                                    .name(name)
                                    .featureKeys(String.join(",", keys))
                                    .build()));
        } catch (DataIntegrityViolationException exception) {
            // The unique constraint also covers concurrent or DB-collation-equivalent names.
            throw new SemoException.ConflictException("프리셋을 저장하지 못했습니다. 같은 이름이 있는지 확인해주세요.");
        }
    }

    /**
     * 소유권을 확인한 개인 프리셋을 삭제한다.
     *
     * 처리 규칙: 프리셋 원장만 삭제하며 모임의 기능 활성화나 운영 기록에는 영향을 주지 않는다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public Long deletePreset(String userKey, Long presetId) {
        Long profileId = requireProfile(userKey, true).getProfileId();
        MenuPreset preset =
                menuPresetRepository
                        .findByMenuPresetIdAndProfileId(presetId, profileId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "MenuPreset", "menuPresetId", presetId));

        menuPresetRepository.delete(preset);

        return presetId;
    }

    private ProfileUser requireProfile(String userKey, boolean forUpdate) {
        if (userKey == null || userKey.isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return (forUpdate
                        ? profileUserRepository.findForUpdateByUserKey(userKey)
                        : profileUserRepository.findByUserKey(userKey))
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "ProfileUser", "userKey", userKey));
    }

    private List<String> normalizeFeatureKeys(List<String> featureKeys) {
        if (featureKeys == null
                || featureKeys.isEmpty()
                || featureKeys.size() > 64
                || featureKeys.stream()
                        .anyMatch(
                                key -> key == null || !key.trim().matches("[A-Za-z0-9_]{1,50}"))) {
            throw new SemoException.ValidationException("저장할 메뉴 구성을 확인해주세요.");
        }

        List<String> keys =
                featureKeys.stream()
                        .map(key -> key.trim().toUpperCase(Locale.ROOT))
                        .distinct()
                        .toList();
        Set<String> availableKeys =
                featureCatalogRepository.findByActiveTrueOrderBySortOrderAscFeatureKeyAsc().stream()
                        .map(FeatureCatalog::getFeatureKey)
                        .collect(Collectors.toSet());

        if (!availableKeys.containsAll(keys)) {
            throw new SemoException.ValidationException(
                    "더 이상 제공하지 않는 기능이 포함되어 있습니다. 메뉴를 새로고침해주세요.");
        }

        return keys;
    }

    private MenuPresetResponse toResponse(MenuPreset preset) {
        return new MenuPresetResponse(
                preset.getMenuPresetId(),
                preset.getName(),
                List.of(preset.getFeatureKeys().split(",")),
                preset.getCreateDate());
    }
}
