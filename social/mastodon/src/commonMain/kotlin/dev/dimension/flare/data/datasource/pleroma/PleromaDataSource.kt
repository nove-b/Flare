package dev.dimension.flare.data.datasource.pleroma

import dev.dimension.flare.data.datasource.mastodon.MastodonDataSource
import dev.dimension.flare.data.datasource.microblog.PostDetailTabs
import dev.dimension.flare.data.datasource.microblog.PostDetailTab
import dev.dimension.flare.data.datasource.microblog.PostDetailFilter
import dev.dimension.flare.data.datasource.microblog.PostDetailFilterOption
import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.datasource.microblog.paging.PagingResult
import dev.dimension.flare.data.datasource.microblog.paging.RemoteLoader
import dev.dimension.flare.data.datasource.microblog.ReactionDataSource
import dev.dimension.flare.data.platform.MastodonCredential
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.ui.model.UiStrings
import dev.dimension.flare.ui.model.UiText
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.asText
import dev.dimension.flare.ui.model.bindMediaProxy
import dev.dimension.flare.ui.model.mapper.render
import dev.dimension.flare.ui.render.toUi
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

internal class PleromaDataSource(
    override val accountKey: MicroBlogKey,
    instance: String,
    credentialFlow: Flow<MastodonCredential>,
) : MastodonDataSource(
        accountKey = accountKey,
        instance = instance,
        credentialFlow = credentialFlow,
    ),
    ReactionDataSource {
    override suspend fun postDetailTabs(statusKey: MicroBlogKey): PostDetailTabs? {
        val tabs = super<MastodonDataSource>.postDetailTabs(statusKey) ?: return null
        val reactions = service.reactionAccounts(statusKey.id)
        val options = reactions.mapNotNull { it.name }.distinct()
        val all = "all"
        val reactionTab = PostDetailTab(
            id = "reactions",
            title = UiStrings.Reactions.asText(),
            filter = options.takeIf { it.isNotEmpty() }?.let {
                PostDetailFilter(
                    options = listOf(PostDetailFilterOption(all, UiStrings.AllReactions.asText())) +
                        it.map { name -> PostDetailFilterOption(name, UiText.Raw(name)) },
                    defaultOptionId = all,
                )
            },
            loader = { selected ->
                object : RemoteLoader<UiTimelineV2> {
                    override suspend fun load(pageSize: Int, request: PagingRequest): PagingResult<UiTimelineV2> {
                        if (request !is PagingRequest.Refresh) return PagingResult(endOfPaginationReached = true)
                        val rows = service.reactionAccounts(statusKey.id)
                            .filter { selected == null || selected == all || it.name == selected }
                            .flatMap { it.accounts }
                            .distinctBy { it.id }
                            .map { account ->
                                val profile = account.render(accountKey = accountKey, host = accountKey.host)
                                UiTimelineV2.User(
                                    value = profile,
                                    createdAt = Instant.DISTANT_PAST.toUi(),
                                    statusKey = profile.key,
                                    accountType = AccountType.Specific(accountKey),
                                ).bindMediaProxy()
                            }
                        return PagingResult(data = rows, endOfPaginationReached = true)
                    }
                }
            },
        )
        return tabs.copy(tabs = tabs.tabs + reactionTab)
    }

    // ponytail: Keep the existing Unicode unit until the Pleroma server rule is verified; CW shares its limit.
    override fun countComposeText(
        content: String,
        spoilerText: String?,
        urlCharacters: Int,
    ): Long = content.length.toLong() + spoilerText.orEmpty().length
}
