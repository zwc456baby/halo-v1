package run.halo.app.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.GenericGenerator;

/**
 * Photo entity
 *
 * @author ryanwang
 * @date 2019-03-12
 */
@Data
@Entity
@Table(name = "photos", indexes = {
    @Index(name = "photos_team", columnList = "team"),
    @Index(name = "photos_create_time", columnList = "create_time")})
@ToString
@EqualsAndHashCode(callSuper = true)
public class Photo extends BaseEntity {

    @Id
    @GeneratedValue(generator = "custom-id")
    @GenericGenerator(name = "custom-id",
        type = run.halo.app.model.entity.support.CustomIdGenerator.class)
    private Integer id;

    /**
     * Picture name.
     */
    @Column(name = "name", nullable = false)
    private String name;

    /**
     * Picture description.
     */
    @Column(name = "description")
    private String description;

    /**
     * Shooting time / creation time.
     */
    @Column(name = "take_time")
    @Temporal(TemporalType.TIMESTAMP)
    private Date takeTime;

    /**
     * Picture location.
     */
    @Column(name = "location")
    private String location;

    /**
     * Thumbnail
     */
    @Column(name = "thumbnail", length = 1023)
    private String thumbnail;

    /**
     * Picture access path.
     */
    @Column(name = "url", length = 1023, nullable = false)
    private String url;

    /**
     * Photo team name.
     */
    @Column(name = "team")
    private String team;

    /**
     * Likes.
     */
    @Column(name = "likes", nullable = false)
    @ColumnDefault("0")
    private Long likes;

    @Override
    public void prePersist() {
        super.prePersist();

        if (takeTime == null) {
            takeTime = this.getCreateTime();
        }

        if (description == null) {
            description = "";
        }

        if (location == null) {
            location = "";
        }

        if (thumbnail == null) {
            thumbnail = "";
        }

        if (team == null) {
            team = "";
        }

        if (likes == null || likes < 0) {
            likes = 0L;
        }
    }
}
