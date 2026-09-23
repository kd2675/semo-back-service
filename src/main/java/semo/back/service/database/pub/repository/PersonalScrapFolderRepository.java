package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.PersonalScrapFolder;

public interface PersonalScrapFolderRepository extends JpaRepository<PersonalScrapFolder, Long> {
    List<PersonalScrapFolder> findByProfileIdOrderByFolderIdAsc(Long profileId);

    Optional<PersonalScrapFolder> findByFolderIdAndProfileId(Long folderId, Long profileId);

    boolean existsByProfileIdAndNameIgnoreCaseAndFolderIdNot(
            Long profileId, String name, Long folderId);

    long countByProfileId(Long profileId);
}
