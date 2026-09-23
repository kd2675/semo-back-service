package semo.back.service.database.pub.repository;

import java.util.List;

import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.PersonalBadgeReceipt;

public interface PersonalBadgeReceiptRepository extends Repository<PersonalBadgeReceipt, Long> {
    List<PersonalBadgeReceipt> findAllById(Iterable<Long> ids);

    <S extends PersonalBadgeReceipt> List<S> saveAll(Iterable<S> receipts);
}
