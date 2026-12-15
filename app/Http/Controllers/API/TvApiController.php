<?php

namespace App\Http\Controllers\API;

use App\Movies;
use App\Services\RssFeedService;
use Illuminate\Support\Facades\Cache;
use URL;

/**
 * Read-only endpoints for the Cineworm Android TV app (android-tv-app/).
 *
 * These are deliberately separate from AndroidApiController so the existing
 * mobile API and website behaviour stay untouched. They use the same
 * sign/salt request format (checkSignSalt) as every other app endpoint.
 * No login or subscription is required, matching the TV app requirement:
 * a free copy with Movies, Live TV, Cinex and news only.
 *
 * NOTE: Cinex films are creator-sale films on the website. Listing them
 * here means the TV app can play them through the existing movies_details
 * endpoint without a creator purchase. That is the client's stated
 * requirement for the TV copy; if that changes, remove the cinex route
 * below and the Cinex row in the app will simply stay empty.
 */
class TvApiController extends MainAPIController
{
    /** Approved Cinex (creator) films, same query as CreatorFilmController@index. */
    public function cinex()
    {
        checkSignSalt($_POST['data']);

        $films = Movies::where('status', 1)
            ->where('upcoming', 0)
            ->where('creator_sale_enabled', 1)
            ->where('creator_sale_status', 'approved')
            ->where('creator_price', '>', 0)
            ->orderByDesc('id')
            ->paginate(24);

        $response = ['cinex' => []];
        foreach ($films as $film) {
            $response['cinex'][] = [
                'movie_id' => $film->id,
                'movie_title' => stripslashes($film->video_title),
                'movie_poster' => URL::to('/' . $film->video_image_thumb),
                'movie_duration' => $film->duration,
                'movie_access' => $film->video_access,
            ];
        }

        return \Response::json([
            'VIDEO_STREAMING_APP' => $response,
            'total_records' => $films->total(),
            'status_code' => 200,
        ]);
    }

    /** News feed items from the same RSS service the website home page uses. */
    public function news()
    {
        checkSignSalt($_POST['data']);

        $items = Cache::remember('tv_app_rss_news_v2', 30 * 60, function () {
            return app(RssFeedService::class)->fetchItems(30, 10);
        });

        $response = ['news' => []];
        foreach ($items as $item) {
            $detailsHtml = $item['details'] ?? '';
            // RssFeedService only reads <enclosure>, which these feeds
            // do not send, so image was always empty. The article image
            // is inside the full-content HTML; extract it here so the
            // website service behaviour stays untouched.
            $image = $item['image'] ?? '';
            if ($image === '' && preg_match(
                '/<img[^>]+src=["\']([^"\']+)["\']/i', $detailsHtml, $m
            )) {
                $image = html_entity_decode($m[1], ENT_QUOTES, 'UTF-8');
            }
            $response['news'][] = [
                'headline' => html_entity_decode(
                    strip_tags($item['headline'] ?? ''), ENT_QUOTES, 'UTF-8'
                ),
                'details' => trim(html_entity_decode(
                    strip_tags($detailsHtml), ENT_QUOTES, 'UTF-8'
                )),
                'created_at' => $item['created_at'] ?? '',
                'link' => $item['link'] ?? '',
                'image' => $image,
                'feed_name' => $item['feed_name'] ?? '',
            ];
        }

        return \Response::json([
            'VIDEO_STREAMING_APP' => $response,
            'total_records' => count($response['news']),
            'status_code' => 200,
        ]);
    }
}
