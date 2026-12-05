package com.editorial.article.model.entity;

import com.editorial.article.model.enums.ReactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Table(name="reactions")
public class Reaction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Enumerated(EnumType.STRING)
    @Column(name="reaction_type", nullable = false)
    private ReactionType reactionType;

    @Column(name="author_account_id", nullable = false)
    private long authorAccountId;

    @OnDelete(action = OnDeleteAction.CASCADE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name="article_id", nullable = false)
    private Article article;

    protected Reaction() {}

    public Reaction(ReactionType reactionType, long authorAccountId, Article parentArticle) {
        this.reactionType = reactionType;
        this.authorAccountId = authorAccountId;
        this.article = parentArticle;
    }

    public long getAuthorAccountId() {
        return authorAccountId;
    }

    public Article getParentArticle() {
        return article;
    }

    public long getId() {
        return id;
    }

    public ReactionType getReactionType() {
        return reactionType;
    }

    public void setReactionType(ReactionType reactionType) {
        this.reactionType = reactionType;
    }
}
