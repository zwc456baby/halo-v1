package run.halo.app.model.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * Journal comment.
 *
 * @author johnniang
 * @date 2019-04-25
 */
@Entity(name = "JournalComment")
@DiscriminatorValue("2")
public class JournalComment extends BaseComment {

}
