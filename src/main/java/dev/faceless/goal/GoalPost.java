package dev.faceless.goal;

import dev.faceless.region.Region3d;
import lombok.Getter;
import lombok.Setter;

@Getter
public class GoalPost {
    private final Region3d region;
    private final PostType postType;
    @Setter private boolean active;

    public GoalPost(Region3d region, PostType postType) {
        this.region = region;
        this.postType = postType;
        this.active = true;
    }

    public enum PostType {
        TRAINING,
        MATCH
    }
}
