package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.CardSong;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CardSongRepository extends JpaRepository<CardSong, UUID> {
}
