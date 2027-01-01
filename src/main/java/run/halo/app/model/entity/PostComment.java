package run.halo.app.model.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * PostComment entity.
 *
 * @author johnniang
 */
@Entity(name = "PostComment")
@DiscriminatorValue("0")
public class PostComment extends BaseComment {

}
