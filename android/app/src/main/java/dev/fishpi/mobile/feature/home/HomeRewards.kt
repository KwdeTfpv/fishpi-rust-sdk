package dev.fishpi.mobile.feature.home

import dev.fishpi.mobile.data.HomeFeedAccount
import dev.fishpi.mobile.data.HomeFeedReviews
import dev.fishpi.mobile.data.RewardIntent
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.homeFeedError
import dev.fishpi.mobile.data.isHomeFeedRejection
import kotlinx.coroutines.CancellationException

internal data class RewardOutcome(val message: String, val pendingDate: Int?, val amount: Long? = null) {
    val confirmed get() = amount != null
}

internal class HomeRewards(private val api: HomeFeedAccount, private val reviews: HomeFeedReviews) {
    suspend fun submit(date: Int, review: Boolean): RewardOutcome {
        val intent = try {
            val existing = reviews.rewards()[date]
            if (review && existing?.date != date || !review && existing != null) {
                return RewardOutcome("本机领取记录已变化，请重新确认。", existing?.date)
            }
            existing ?: RewardIntent(date).also { reviews.save(it) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { return RewardOutcome(homeFeedError(e, "无法读写本机核对记录，未发送请求。"), if (review) date else null) }

        val result = try {
            val receipt = api.claim(intent)
            if (receipt.date != date || !receipt.claimed) return RewardOutcome("$date 领取回执不符，请使用原请求核对。", date)
            val day = "${date / 10000} 年 ${date / 100 % 100} 月 ${date % 100} 日"
            RewardOutcome("$day 的活跃奖励已领取", null, amount = receipt.amount)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (!e.isHomeFeedRejection() || (review && !(e is AccountFailure && e.status == 409))) {
                return RewardOutcome("${homeFeedError(e, "未取得领取回执")} 保留 ${intent.date} 的原请求，须手动核对。", intent.date)
            }
            RewardOutcome(if (e is AccountFailure && e.status == 409) "服务未受理本次领取；奖励可能已领取、已跨日或不可领，请查看最新状态。"
                else homeFeedError(e, "服务未接受本次领取"), null)
        }
        return try { reviews.finish(intent); result }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { result.copy(message = result.message + "；未能移除本机记录，可用原请求再次核对。", pendingDate = date) }
    }
}
