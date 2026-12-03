package cl.rankkings.identity_service.repository;

import cl.rankkings.identity_service.model.FavoriteRelation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FavoriteRepository extends JpaRepository<FavoriteRelation, String> {
    Optional<FavoriteRelation> findByUserIdAndFavoriteUserId(String userId, String favoriteUserId);
    boolean existsByUserIdAndFavoriteUserId(String userId, String favoriteUserId);
    List<FavoriteRelation> findByUserId(String userId);
    List<FavoriteRelation> findByFavoriteUserId(String favoriteUserId);
}
