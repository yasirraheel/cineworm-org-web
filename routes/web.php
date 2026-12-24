<?php

use App\Http\Controllers\ChatController;
use App\Http\Controllers\GameRoomController;
use App\Http\Controllers\MoviesController;
use Illuminate\Support\Facades\Artisan;
use Illuminate\Support\Facades\Route;
use Illuminate\Support\Facades\Session;

/*
|--------------------------------------------------------------------------
| Web Routes
|--------------------------------------------------------------------------
|
| Here is where you can register web routes for your application. These
| routes are loaded by the RouteServiceProvider within a group which
| contains the "web" middleware group. Now create something great!
|
*/

/*Route::get('/', function () {
    return view('welcome');
});*/

// PWA Routes
Route::get('/manifest.json', 'ManifestController@generate')->name('pwa.manifest');
Route::get('/sw.js', 'ManifestController@serviceWorker')->name('pwa.serviceworker');
Route::get('/offline', function() {
    $pwa_settings = \App\PwaSettings::getSettings();
    return view('offline', compact('pwa_settings'));
})->name('pwa.offline');

// Reel2Reel Video Editor Route
Route::get('/reel2reel/{any?}', function ($any = null) {
    if ($any) {
        $file = public_path('reel2reel/' . $any);
        if (is_file($file)) {
            $ext = pathinfo($file, PATHINFO_EXTENSION);
            $mimeTypes = [
                'css'   => 'text/css',
                'js'    => 'application/javascript',
                'wasm'  => 'application/wasm',
                'json'  => 'application/json',
                'svg'   => 'image/svg+xml',
                'png'   => 'image/png',
                'jpg'   => 'image/jpeg',
                'woff2' => 'font/woff2',
            ];
            $headers = isset($mimeTypes[$ext]) ? ['Content-Type' => $mimeTypes[$ext]] : [];
            return response()->file($file, $headers);
        }
    }
    if (!\Illuminate\Support\Facades\Auth::check()) {
        return redirect('login');
    }
    $indexPath = public_path('reel2reel/index.html');
    if (is_file($indexPath)) {
        return response()->file($indexPath, ['Content-Type' => 'text/html']);
    }
    abort(404);
})->where('any', '.*');

// Temporary route to clear cache - REMOVE after use
Route::get('/clear-all-cache', function() {
    try {
        // Clear view cache manually
        $viewPath = storage_path('framework/views');
        $files = glob($viewPath . '/*.php');
        foreach($files as $file) {
            if(is_file($file) && basename($file) !== '.gitignore') {
                unlink($file);
            }
        }

        return 'Cache cleared successfully! Views deleted: ' . count($files);
    } catch (\Exception $e) {
        return 'Error: ' . $e->getMessage();
    }
});

 Route::get('livetv/stumble/play', 'LiveTvController@stumble_random')->name('stumble_random');
Route::post('comments/add', 'CommentsController@add');
Route::get('comments/get', 'CommentsController@getComments');

// Newsletter Public Routes
Route::post('newsletter/subscribe', 'NewsletterPublicController@subscribe');
Route::get('newsletter/unsubscribe/{token}', 'NewsletterPublicController@unsubscribe');
Route::post('newsletter/resubscribe/{token}', 'NewsletterPublicController@resubscribe');

Route::group(['namespace' => 'Admin', 'prefix' => 'admin'], function () {
    Route::get('movies', 'MoviesController@movies_list');
    Route::get('movies/add_movie', 'MoviesController@addMovie');
    // Route::get('user/movies/add_movie', 'MoviesController@addMovieByUser');
    Route::get('movies/edit_movie/{id}', 'MoviesController@editMovie');
     Route::get('movies/subtitle/{id}', 'MoviesController@genSubtitle');
     Route::get('movies/extract_audio/{id}', 'MoviesController@extractAudio');
    Route::post('movies/add_edit_movie', 'MoviesController@addnew');
    Route::get('movies/delete/{id}', 'MoviesController@delete');

    // Subtitle AJAX routes
    Route::post('movies/upload_srt', 'MoviesController@upload_srt');
    Route::post('movies/generate_srt', 'MoviesController@generate_srt');

    Route::get('dashboard', 'DashboardController@index');
    Route::get('login', ['as' => 'login', 'uses' => 'IndexController@index']);

    Route::post('login', 'IndexController@postLogin');
    Route::get('logout', 'IndexController@logout');


    Route::middleware('admin')->group(function () {
        Route::get('/', 'IndexController@index');
        Route::get('/getYoutubeVideoUrl', 'IndexController@getYoutubeVideoUrl');

        Route::get('profile', 'AdminController@profile');
        Route::post('profile', 'AdminController@updateProfile');
        Route::get('verify_purchase', 'AdminController@verify_purchase');
        //Route::post('verify_purchase', 'AdminController@verify_purchase_update');
        Route::get('email', 'EmailManagementController@showEmail');

        Route::get('settings', 'SettingsController@settings');

        // Affiliate program management
        Route::get('affiliate', 'AffiliateController@index')->name('admin.affiliate.index');
        Route::post('affiliate/settings', 'AffiliateController@updateSettings')->name('admin.affiliate.settings');
        Route::post('affiliate/tiers', 'AffiliateController@storeTier')->name('admin.affiliate.tiers.store');
        Route::post('affiliate/tiers/{id}', 'AffiliateController@updateTier')->name('admin.affiliate.tiers.update');
        Route::post('affiliate/tiers/{id}/delete', 'AffiliateController@deleteTier')->name('admin.affiliate.tiers.delete');
        Route::post('affiliate/commissions/{id}/approve', 'AffiliateController@approveCommission')->name('admin.affiliate.commissions.approve');
        Route::post('affiliate/commissions/{id}/reject', 'AffiliateController@rejectCommission')->name('admin.affiliate.commissions.reject');
        Route::post('affiliate/payouts/{id}/approve', 'AffiliateController@approvePayout')->name('admin.affiliate.payouts.approve');
        Route::post('affiliate/payouts/{id}/reject', 'AffiliateController@rejectPayout')->name('admin.affiliate.payouts.reject');
        Route::post('affiliate/payouts/{id}/paid', 'AffiliateController@markPayoutPaid')->name('admin.affiliate.payouts.paid');

        // ── CineMeet Manager ──────────────────────────────────────────────────
        Route::prefix('cinemeet')->name('admin.cinemeet.')->group(function () {
            Route::get('/',           'CinemeetController@dashboard')      ->name('dashboard');
            Route::get('/branding',   'CinemeetController@branding')       ->name('branding');
            Route::post('/branding',  'CinemeetController@updateBranding');
            Route::get('/homepage',   'CinemeetController@homepage')       ->name('homepage');
            Route::post('/homepage',  'CinemeetController@updateHomepage');
            Route::get('/social',     'CinemeetController@social')         ->name('social');
            Route::post('/social',    'CinemeetController@updateSocial');
            Route::get('/visibility', 'CinemeetController@visibility')     ->name('visibility');
            Route::post('/visibility','CinemeetController@updateVisibility');
            Route::get('/seo',        'CinemeetController@seo')            ->name('seo');
            Route::post('/seo',       'CinemeetController@updateSeo');
            Route::get('/server',     'CinemeetController@serverSettings') ->name('server');
            Route::post('/server',    'CinemeetController@updateServerSettings');
            Route::get('/api-docs',   'CinemeetController@apiDocs')        ->name('api-docs');
            Route::post('/restart',   'CinemeetController@restart')        ->name('restart');
            Route::get('/status',     'CinemeetController@getStatus')      ->name('status');
        });
        // ─────────────────────────────────────────────────────────────────────

        Route::get('whatsapp', 'WhatsappController@index');
        Route::get('whatsapp/lists', 'WhatsappController@lists');
        Route::post('whatsapp/lists/save', 'WhatsappController@saveList');
        Route::get('whatsapp/lists/{id}/contacts', 'WhatsappController@contacts');
        Route::post('whatsapp/lists/{id}/contacts/save', 'WhatsappController@saveContact');
        Route::post('whatsapp/lists/{id}/contacts/import', 'WhatsappController@importContacts');
        Route::get('whatsapp/lists/{id}/contacts/sample-file', 'WhatsappController@downloadSampleContactsFile');
        Route::get('whatsapp/lists/{list_id}/contacts/delete/{contact_id}', 'WhatsappController@deleteContact');
        Route::get('whatsapp/campaigns', 'WhatsappController@campaigns');
        Route::get('whatsapp/campaigns/create', 'WhatsappController@campaignForm');
        Route::get('whatsapp/campaigns/edit/{id}', 'WhatsappController@campaignForm');
        Route::post('whatsapp/campaigns/save', 'WhatsappController@saveCampaign');
        Route::get('whatsapp/campaigns/{id}', 'WhatsappController@showCampaign');
        Route::post('whatsapp/campaigns/{id}/launch', 'WhatsappController@launchCampaign');
        Route::post('whatsapp/campaigns/{id}/pause', 'WhatsappController@pauseCampaign');
        Route::post('whatsapp/campaigns/{id}/resume', 'WhatsappController@resumeCampaign');
        Route::post('whatsapp/campaigns/{id}/process', 'WhatsappController@processCampaign');
        Route::post('whatsapp/connect', 'WhatsappController@connect');
        Route::get('whatsapp/status', 'WhatsappController@status');
        Route::post('whatsapp/send', 'WhatsappController@send');
        Route::post('whatsapp/logout', 'WhatsappController@logout');

        Route::get('find_imdb_movie', 'ImportImdbController@find_imdb_movie');
        Route::get('find_imdb_show', 'ImportImdbShowController@find_imdb_show');
        Route::get('find_imdb_episode', 'ImportImdbShowController@find_imdb_episode');


        Route::get('language', 'LanguageController@languag_list');
        Route::get('language/add_language', 'LanguageController@addLanguage');
        Route::get('language/edit_language/{id}', 'LanguageController@editLanguage');
        Route::post('language/add_edit_language', 'LanguageController@addnew');
        Route::get('language/delete/{id}', 'LanguageController@delete');

        Route::get('genres', 'GenresController@genres_list');
        Route::get('genres/add_genre', 'GenresController@addGenre');
        Route::get('genres/edit_genre/{id}', 'GenresController@editGenre');
        Route::post('genres/add_edit_genre', 'GenresController@addnew');
        Route::get('genres/delete/{id}', 'GenresController@delete');

        Route::get('comments', 'CommentsController@comments_list');
        Route::get('comments/approve/{id}', 'CommentsController@approve');
        Route::get('comments/unapprove/{id}', 'CommentsController@unapprove');
        Route::get('comments/delete/{id}', 'CommentsController@delete');


        Route::get('series', 'SeriesController@series_list');
        Route::get('series/add_series', 'SeriesController@addSeries');
        Route::get('series/edit_series/{id}', 'SeriesController@editSeries');
        Route::post('series/add_edit_series', 'SeriesController@addnew');
        Route::get('series/delete/{id}', 'SeriesController@delete');


        Route::get('season', 'SeasonController@season_list');
        Route::get('season/add_season', 'SeasonController@addSeason');
        Route::get('season/edit_season/{id}', 'SeasonController@editSeason');
        Route::post('season/add_edit_season', 'SeasonController@addnew');
        Route::get('season/delete/{id}', 'SeasonController@delete');

        Route::get('episodes', 'EpisodesController@episodes_list');
        Route::get('episodes/add_episode', 'EpisodesController@addEpisode');
        Route::get('episodes/edit_episode/{id}', 'EpisodesController@editEpisode');
        Route::post('episodes/add_edit_episode', 'EpisodesController@addnew');
        Route::get('episodes/duplicate_episode/{id}', 'EpisodesController@duplicateEpisode');
        Route::get('episodes/delete/{id}', 'EpisodesController@delete');

        Route::get('ajax_get_season/{id}', 'EpisodesController@ajax_get_season_list');

        Route::get('sports_category', 'SportsCategoryController@category_list');
        Route::get('sports_category/add_category', 'SportsCategoryController@addCategory');
        Route::get('sports_category/edit_category/{id}', 'SportsCategoryController@editCategory');
        Route::post('sports_category/add_edit_category', 'SportsCategoryController@addnew');
        Route::get('sports_category/delete/{id}', 'SportsCategoryController@delete');

        Route::get('sports', 'SportsController@sports_video_list');
        Route::get('sports/add_video', 'SportsController@addVideo');
        Route::get('sports/edit_video/{id}', 'SportsController@editVideo');
        Route::post('sports/add_edit_video', 'SportsController@addnew');
        Route::get('sports/delete/{id}', 'SportsController@delete');

        Route::get('tv_category', 'TvCategoryController@category_list');
        Route::get('tv_category/add_category', 'TvCategoryController@addCategory');
        Route::get('tv_category/edit_category/{id}', 'TvCategoryController@editCategory');
        Route::post('tv_category/add_edit_category', 'TvCategoryController@addnew');
        Route::get('tv_category/delete/{id}', 'TvCategoryController@delete');

        Route::get('live_tv', 'LiveTvController@live_tv_list');
        Route::get('live_tv/submissions', 'LiveTvController@submissions')->name('admin.live-tv.submissions');
        Route::post('live_tv/submissions/{id}/approve', 'LiveTvController@approveSubmission')->name('admin.live-tv.submissions.approve');
        Route::post('live_tv/submissions/{id}/reject', 'LiveTvController@rejectSubmission')->name('admin.live-tv.submissions.reject');
        Route::get('live_tv/add_live_tv', 'LiveTvController@addTv');
        Route::get('live_tv/edit_live_tv/{id}', 'LiveTvController@editTv');
        Route::post('live_tv/add_edit_live_tv', 'LiveTvController@addnew');
        Route::get('live_tv/delete/{id}', 'LiveTvController@delete');


        Route::get('slider', 'SliderController@slider_list');
        Route::get('slider/add_slider', 'SliderController@addSlider');
        Route::get('slider/edit_slider/{id}', 'SliderController@editSlider');
        Route::post('slider/add_edit_slider', 'SliderController@addnew');
        Route::get('slider/delete/{id}', 'SliderController@delete');

        Route::get('home_sections', 'HomeSectionsController@list');
        Route::get('home_sections/add', 'HomeSectionsController@add');
        Route::get('home_sections/edit/{id}', 'HomeSectionsController@edit');
        Route::post('home_sections/add_edit', 'HomeSectionsController@addnew');
        Route::get('home_sections/delete/{id}', 'HomeSectionsController@delete');


        Route::get('users', 'UsersController@user_list');
        Route::get('users/add_user', 'UsersController@addUser');
        Route::get('users/edit_user/{id}', 'UsersController@editUser');
        Route::post('users/add_edit_user', 'UsersController@addnew');
        Route::get('users/delete/{id}', 'UsersController@delete');
        Route::get('users/history/{id}', 'UsersController@user_history');
        Route::get('users/export', 'UsersController@user_export');
        Route::get('users/promotional-email', 'UsersController@promotionalEmailView');
        Route::get('users/promotional-email/search-users', 'UsersController@searchUsersForEmail');
        Route::post('users/promotional-email/send', 'UsersController@sendPromotionalEmail');
        Route::post('users/promotional-email/test', 'UsersController@testPromotionalEmail');

        Route::get('sub_admin', 'UsersController@admin_user_list');
        Route::get('sub_admin/add_user', 'UsersController@admin_addUser');
        Route::get('sub_admin/edit_user/{id}', 'UsersController@admin_editUser');
        Route::post('sub_admin/add_edit_user', 'UsersController@admin_addnew');
        Route::get('sub_admin/delete/{id}', 'UsersController@admin_delete');

        Route::get('deleted_users', 'UsersController@deleted_user_list');

        Route::get('subscription_plan', 'SubscriptionPlanController@subscription_plan_list');
        Route::get('subscription_plan/add_plan', 'SubscriptionPlanController@addSubscriptionPlan');
        Route::get('subscription_plan/edit_plan/{id}', 'SubscriptionPlanController@editSubscriptionPlan');
        Route::post('subscription_plan/add_edit_plan', 'SubscriptionPlanController@addnew');
        Route::get('subscription_plan/delete/{id}', 'SubscriptionPlanController@delete');

        Route::get('plan_features', 'PlanFeaturesController@index');
        Route::post('plan_features/save', 'PlanFeaturesController@save');
        Route::get('plan_features/delete/{id}', 'PlanFeaturesController@delete');

        // Admin Job Listings
        Route::get('job_listings', 'JobListingController@index');
        Route::get('job_listings/add', 'JobListingController@create');
        Route::post('job_listings/store', 'JobListingController@store');
        Route::get('job_listings/show/{id}', 'JobListingController@show');
        Route::get('job_listings/approve/{id}', 'JobListingController@approve');
        Route::get('job_listings/unapprove/{id}', 'JobListingController@unapprove');
        Route::get('job_listings/delete/{id}', 'JobListingController@delete');

        Route::get('transactions', 'TransactionsController@transactions_list');
        Route::post('transactions/export', 'TransactionsController@transactions_export');

        Route::get('pages', 'PagesController@pages_list');
        Route::get('pages/add', 'PagesController@add');
        Route::get('pages/edit/{id}', 'PagesController@edit');
        Route::post('pages/add_edit', 'PagesController@addnew');
        Route::get('pages/delete/{id}', 'PagesController@delete');

        Route::get('awards', 'AwardsController@index');

        Route::get('news_ticker', 'NewsTickerController@index');
        Route::post('news_ticker/save', 'NewsTickerController@save');
        Route::get('news_ticker/edit/{id}', 'NewsTickerController@edit');
        Route::get('news_ticker/delete/{id}', 'NewsTickerController@delete');
        Route::get('news_ticker/approve/{id}', 'NewsTickerController@approve');
        Route::get('news_ticker/unapprove/{id}', 'NewsTickerController@unapprove');

        Route::get('rss_feeds', 'RssFeedController@index');
        Route::post('rss_feeds/save', 'RssFeedController@save');
        Route::get('rss_feeds/edit/{id}', 'RssFeedController@edit');
        Route::get('rss_feeds/delete/{id}', 'RssFeedController@delete');


        Route::get('general_settings', 'SettingsController@general_settings');
        Route::post('general_settings', 'SettingsController@update_general_settings');
        Route::get('email_settings', 'SettingsController@email_settings');
        Route::post('email_settings', 'SettingsController@update_email_settings');
        Route::get('test_smtp_settings', 'SettingsController@test_smtp_settings');
        Route::get('payment_settings', 'SettingsController@payment_settings');
        Route::post('payment_settings', 'SettingsController@update_payment_settings');
        Route::get('social_login_settings', 'SettingsController@social_login_settings');
        Route::post('social_login_settings', 'SettingsController@update_social_login_settings');

        Route::get('menu_settings', 'SettingsController@menu_settings');
        Route::post('menu_settings', 'SettingsController@update_menu_settings');

        Route::get('pwa_settings', 'PwaController@index');
        Route::post('pwa_settings', 'PwaController@update');
        Route::post('pwa_generate_icons', 'PwaController@generateIcons');
        Route::delete('pwa_clear_cache', 'PwaController@clearCache');

        Route::get('player_settings', 'SettingsPlayerController@player_settings');
        Route::post('player_settings', 'SettingsPlayerController@update_player_settings');

        Route::get('player_ad_settings', 'SettingsPlayerController@player_ad_settings');
        Route::post('player_ad_settings', 'SettingsPlayerController@update_player_ad_settings');

        Route::get('recaptcha_settings', 'SettingsController@recaptcha_settings');
        Route::post('recaptcha_settings', 'SettingsController@update_recaptcha_settings');

        Route::get('web_ads_settings', 'SettingsController@web_ads_settings');
        Route::post('web_ads_settings', 'SettingsController@update_web_ads_settings');
        Route::get('web_ads_settings/delete/{id}', 'SettingsController@web_ads_settings_delete');

        Route::post('createBtn', 'SettingsController@createBtnBanner');
        Route::get('editBtn/{id}', 'SettingsController@editBtnBanner');
        Route::post('updateBtn/{id}', 'SettingsController@updateBtnBanner');
        Route::get('deleteBtn/{id}', 'SettingsController@deleteBtnBanner');


        Route::get('generateScreenshot', function () {
            $page_title='Generate Screenshot';
            $thumnails = \App\Models\Thumbnail::paginate(10);
            return view('admin.generate_screenshot',compact('page_title','thumnails') ); // Replace 'your_view_name' with the actual name of your view
        });

        Route::post('generateScreenshot', 'SettingsController@store_generateScreenshot');



        Route::get('google_drive_api', 'SettingsController@google_drive_api');
        Route::post('google_drive_api', 'SettingsController@google_drive_api_store');
        Route::get('google_drive_api/delete/{id}', 'SettingsController@google_drive_api_delete');


        Route::get('site_maintenance', 'SettingsController@site_maintenance');
        Route::post('site_maintenance', 'SettingsController@update_site_maintenance');

        Route::post('site_maintenance_on_off', 'SettingsController@site_maintenance_on_off');

        Route::get('verify_purchase_app', 'SettingsAndroidAppController@verify_purchase_app');
        Route::post('verify_purchase_app', 'SettingsAndroidAppController@verify_purchase_app_update');

        Route::get('android_settings', 'SettingsAndroidAppController@android_settings');
        Route::post('android_settings', 'SettingsAndroidAppController@update_android_settings');
        Route::get('android_notification', 'SettingsAndroidAppController@android_notification');
        Route::post('android_notification', 'SettingsAndroidAppController@send_android_notification');

        Route::get('ad_list', 'AppAdsController@list');
        Route::get('ad_list/edit/{id}', 'AppAdsController@edit');
        Route::post('ad_list/admob', 'AppAdsController@admob');
        Route::post('ad_list/startapp', 'AppAdsController@startapp');
        Route::post('ad_list/facebook', 'AppAdsController@facebook');
        Route::post('ad_list/applovins', 'AppAdsController@applovins');
        Route::post('ad_list/wortise', 'AppAdsController@wortise');

        Route::get('coupons', 'CouponsController@coupons');
        Route::get('coupons/addcoupon', 'CouponsController@addeditCoupons');
        Route::get('coupons/addcoupon/{id}', 'CouponsController@editCoupons');
        Route::post('coupons/addcoupon', 'CouponsController@addnew');
        Route::get('coupons/delete/{id}', 'CouponsController@delete');


        Route::get('actor', 'ActorController@list');
        Route::get('actor/add', 'ActorController@add');
        Route::get('actor/edit/{id}', 'ActorController@edit');
        Route::post('actor/add_edit', 'ActorController@addnew');
        Route::get('actor/delete/{id}', 'ActorController@delete');

        Route::get('director', 'DirectorController@list');
        Route::get('director/add', 'DirectorController@add');
        Route::get('director/edit/{id}', 'DirectorController@edit');
        Route::post('director/add_edit', 'DirectorController@addnew');
        Route::get('director/delete/{id}', 'DirectorController@delete');

        Route::get('payment_gateway', 'PaymentGatewayController@list');
        Route::get('payment_gateway/edit/{id}', 'PaymentGatewayController@edit');
        Route::post('payment_gateway/paypal', 'PaymentGatewayController@paypal');
        Route::post('payment_gateway/stripe', 'PaymentGatewayController@stripe');
        Route::post('payment_gateway/razorpay', 'PaymentGatewayController@razorpay');
        Route::post('payment_gateway/paystack', 'PaymentGatewayController@paystack');
        Route::post('payment_gateway/instamojo', 'PaymentGatewayController@instamojo');
        Route::post('payment_gateway/payu', 'PaymentGatewayController@payu');
        Route::post('payment_gateway/mollie', 'PaymentGatewayController@mollie');
        Route::post('payment_gateway/flutterwave', 'PaymentGatewayController@flutterwave');
        Route::post('payment_gateway/paytm', 'PaymentGatewayController@paytm');
        Route::post('payment_gateway/cashfree', 'PaymentGatewayController@cashfree');
        Route::post('payment_gateway/coingate', 'PaymentGatewayController@coingate');
        Route::post('payment_gateway/banktransfer', 'PaymentGatewayController@banktransfer');

        Route::get('promo_mail/servers', 'PromotionalMailController@servers');
        Route::get('promo_mail/servers/add', 'PromotionalMailController@addServer');
        Route::get('promo_mail/servers/edit/{id}', 'PromotionalMailController@editServer');
        Route::get('promo_mail/servers/test/{id}', 'PromotionalMailController@testServer');
        Route::post('promo_mail/servers/save', 'PromotionalMailController@saveServer');
        Route::get('promo_mail/servers/delete/{id}', 'PromotionalMailController@deleteServer');

        Route::get('promo_mail/sending-domains', 'PromotionalMailController@sendingDomains');
        Route::get('promo_mail/sending-domains/add', 'PromotionalMailController@addSendingDomain');
        Route::get('promo_mail/sending-domains/edit/{id}', 'PromotionalMailController@editSendingDomain');
        Route::get('promo_mail/sending-domains/dns/{id}', 'PromotionalMailController@sendingDomainDns');
        Route::get('promo_mail/sending-domains/verify/{id}', 'PromotionalMailController@verifySendingDomain');
        Route::post('promo_mail/sending-domains/regenerate/{id}', 'PromotionalMailController@regenerateSendingDomainKeys');
        Route::post('promo_mail/sending-domains/save', 'PromotionalMailController@saveSendingDomain');
        Route::get('promo_mail/sending-domains/delete/{id}', 'PromotionalMailController@deleteSendingDomain');

        Route::get('promo_mail/tracking-domains', 'PromotionalMailController@trackingDomains');
        Route::get('promo_mail/tracking-domains/add', 'PromotionalMailController@addTrackingDomain');
        Route::get('promo_mail/tracking-domains/edit/{id}', 'PromotionalMailController@editTrackingDomain');
        Route::post('promo_mail/tracking-domains/save', 'PromotionalMailController@saveTrackingDomain');
        Route::get('promo_mail/tracking-domains/delete/{id}', 'PromotionalMailController@deleteTrackingDomain');

        Route::get('cron_monitor', 'CronMonitorController@index');
        Route::post('cron_monitor/run-now', 'CronMonitorController@runNow');

        Route::post('ajax_status', 'ActionsController@ajax_status');
        Route::post('ajax_delete', 'ActionsController@ajax_delete');

        // ── Newsletter Manager ──────────────────────────────────────────────
        Route::get('newsletter/subscribers', 'NewsletterController@subscribers');
        Route::post('newsletter/add', 'NewsletterController@addSubscriber');
        Route::post('newsletter/toggle-status/{id}', 'NewsletterController@toggleStatus');
        Route::post('newsletter/delete/{id}', 'NewsletterController@deleteSubscriber');
        Route::get('newsletter/export', 'NewsletterController@exportSubscribers');
        Route::get('newsletter/send', 'NewsletterController@composeView');
        Route::post('newsletter/send-test', 'NewsletterController@sendTestEmail');
        Route::post('newsletter/send', 'NewsletterController@sendNewsletter');
        // ─────────────────────────────────────────────────────────────────

        //Route::get('maintenance/{mode}', 'SettingsController@maintenance');

        Route::get('maintenance/{mode}', 'SettingsController@maintenance')->where('mode', 'down|up');

        Route::get('{type}', 'SettingsController@adButtonsBanners')->where('type', 'buttons|banners');

        Route::get('/clear-cache', function() {
            Artisan::call('cache:clear');
            Artisan::call('config:clear');
            Artisan::call('config:cache');
            Artisan::call('route:clear');
            Artisan::call('view:clear');
            Artisan::call('optimize:clear');

            // Flash success message
            Session::flash('flash_message', 'Command run successfully');

            return redirect()->back();
        })->name('admin.clear.cache');

    });
});

//Site

Route::get('/', 'IndexController@index');

Route::get('collections/{slug}/{id}', 'IndexController@home_collections');

Route::get('movies', 'MoviesController@movies')->name('movies');
Route::get('movies/details/{slug}/{id}', 'MoviesController@movies_details');
Route::get('movies/watch/{slug}/{id}', 'MoviesController@movies_watch');

// Creator-owned paid films. The landing page is public; checkout and playback
// are protected and the stream itself is only available after a verified sale.
Route::get('cinex', 'CreatorFilmController@index')->name('cinex');
// Keep old shared links/bookmarks working after the CineFlix -> Cinex rename.
Route::get('cineflix', function () {
    return redirect()->route('cinex', [], 301);
})->name('cineflix');

// Hand the authenticated Cineworm account to CineStock through a short-lived,
// signed URL. The stock app validates the same shared account-sync secret.
Route::get('stock/sso', function () {
    $stockUrl = rtrim((string) env('STOCK_APP_URL', 'https://stock.cineworm.org'), '/');

    if (!\Auth::check()) {
        return redirect()->away($stockUrl . '/login');
    }

    $secret = (string) config('services.account_sync.secret');
    if ($secret === '') {
        return redirect()->away($stockUrl . '/login');
    }

    $payload = rtrim(strtr(base64_encode(json_encode([
        'email' => strtolower(trim((string) \Auth::user()->email)),
        'expires_at' => time() + 60,
    ], JSON_UNESCAPED_SLASHES)), '+/', '-_'), '=');
    $signature = hash_hmac('sha256', $payload, $secret);

    return redirect()->away($stockUrl . '/sso/consume?payload=' . rawurlencode($payload) . '&signature=' . rawurlencode($signature));
})->name('stock.sso');
Route::middleware('auth')->group(function () {
    Route::get('creator-films/paypal/success', 'CreatorFilmController@paypalSuccess')->name('creator-films.paypal.success');
    Route::get('creator-films/paypal/fail', 'CreatorFilmController@paypalFail')->name('creator-films.paypal.fail');
    Route::get('creator-films/stripe/success', 'CreatorFilmController@stripeSuccess')->name('creator-films.stripe.success');
    Route::get('creator-films/{id}/checkout', 'CreatorFilmController@checkout')->name('creator-films.checkout');
    Route::get('creator-films/{id}/paypal/pay', 'CreatorFilmController@paypalPay')->name('creator-films.paypal.pay');
    Route::get('creator-films/{id}/stripe/pay', 'CreatorFilmController@stripePay')->name('creator-films.stripe.pay');
    Route::get('creator-films/{slug}/{id}/watch', 'CreatorFilmController@watch')->name('creator-films.watch');
    Route::get('creator-films/{id}/stream', 'CreatorFilmController@stream')->name('creator-films.stream');
});
Route::get('creator-films/{slug}/{id}', 'CreatorFilmController@show')->name('creator-films.show');

Route::get('movies/{slug}/{id}', 'MoviesController@movies_details')->name('movies_single');

if (getcong('menu_shows')) {
    Route::get('shows', 'ShowsController@shows');

    Route::get('shows/details/{series_slug}/{id}', 'ShowsController@show_details');

    Route::get('shows/{series_slug}/seasons/{season_slug}/{id}', 'ShowsController@season_episodes');

    Route::get('shows/{series_slug}/{episodes_slug}/{id}', 'ShowsController@episodes_details')->name('episodes_single');
}

if (getcong('menu_sports')) {
    Route::get('sports', 'SportsController@sports');
    Route::get('sports/{slug}', 'SportsController@sports_by_category');
    Route::get('sports/details/{slug}/{id}', 'SportsController@sports_details');
    Route::get('sports/watch/{slug}/{id}', 'SportsController@sports_watch');
}

if (getcong('menu_livetv')) {
    Route::get('livetv', 'LiveTvController@live_tv_list');
    Route::get('livetv/{slug}', 'LiveTvController@live_tv_by_category');
    Route::get('livetv/details/{slug}/{id}', 'LiveTvController@live_tv_details');
    Route::get('livetv/watch/{slug}/{id}', 'LiveTvController@live_tv_single');
    // Route::get('livetv/stumble/play', 'LiveTvController@stumble_random')->name('stumble_random');
}

/*========================================*/

// AJAX route for stumble (get random movie)
Route::get('ajax/get-random-movie', 'IndexController@getRandomMovie')->name('ajax.random.movie');

Route::get('login', 'IndexController@login');
Route::post('login', 'IndexController@postLogin');

Route::get('auth/google', 'Auth\GoogleController@redirectToGoogle');
Route::get('auth/google/callback', 'Auth\GoogleController@handleGoogleCallback');

Route::get('auth/facebook', 'Auth\FacebookController@redirectToFacebook');
Route::get('auth/facebook/callback', 'Auth\FacebookController@handleFacebookCallback');

Route::get('signup', 'IndexController@signup');
Route::post('signup', 'IndexController@postSignup');

// Public affiliate landing and referral attribution
Route::get('affiliate', 'AffiliateController@landing')->name('affiliate.landing');
Route::get('affiliate/ref/{code}', 'AffiliateController@referral')->name('affiliate.referral');
Route::post('affiliate/payout', 'AffiliateController@requestPayout')->middleware('auth')->name('affiliate.payout');

// Email Verification Routes
Route::get('email/verify', 'Auth\EmailVerificationController@notice')->name('verification.notice');
Route::get('email/verify/{id}/{hash}', 'Auth\EmailVerificationController@verify')->name('verification.verify');
Route::post('email/resend', 'Auth\EmailVerificationController@resend')->name('verification.resend');

Route::get('logout', 'IndexController@logout');

Route::get('logout_user_remotely/{session_id}', 'IndexController@logout_user_remotely');
Route::get('check_user_remotely_logout_or_not/{session_id}', 'IndexController@check_user_remotely_logout_or_not');
Route::get('cron/task-run/{token}', 'Admin\CronMonitorController@trigger');

Route::get('dashboard', 'UserController@dashboard');
Route::get('sso/syndicate', 'UserController@syndicateSso')->middleware('auth')->name('syndicate.sso');
Route::get('profile', 'UserController@profile');
Route::post('profile', 'UserController@editprofile');
Route::post('phone_update', 'UserController@phone_update');
Route::get('watchlist', 'UserController@my_watchlist');
Route::get('account_delete', 'UserController@account_delete');
Route::group(['prefix' => 'user/live-tv', 'as' => 'user.live-tv.'], function () {
    Route::get('/', 'UserLiveTvSubmissionController@index')->name('index');
    Route::get('/create', 'UserLiveTvSubmissionController@create')->name('create');
    Route::post('/', 'UserLiveTvSubmissionController@store')->name('store');
});
Route::get('promotions', 'UserPromotionController@index');
Route::get('promotions/lists', 'UserPromotionController@lists');
Route::post('promotions/lists/save', 'UserPromotionController@saveList');
Route::get('promotions/lists/{id}/contacts', 'UserPromotionController@contacts');
Route::post('promotions/lists/{id}/contacts/save', 'UserPromotionController@saveContact');
Route::post('promotions/lists/{id}/contacts/import', 'UserPromotionController@importContacts');
Route::get('promotions/lists/{id}/contacts/sample-file', 'UserPromotionController@downloadSampleContactsFile');
Route::get('promotions/lists/{list_id}/contacts/delete/{contact_id}', 'UserPromotionController@deleteContact');
Route::get('promotions/campaigns', 'UserPromotionController@campaigns');
Route::get('promotions/campaigns/create', 'UserPromotionController@campaignForm');
Route::get('promotions/campaigns/edit/{id}', 'UserPromotionController@campaignForm');
Route::post('promotions/campaigns/save', 'UserPromotionController@saveCampaign');
Route::get('promotions/campaigns/{id}', 'UserPromotionController@showCampaign');
Route::post('promotions/campaigns/{id}/launch', 'UserPromotionController@launchCampaign');
Route::post('promotions/campaigns/{id}/pause', 'UserPromotionController@pauseCampaign');
Route::post('promotions/campaigns/{id}/resume', 'UserPromotionController@resumeCampaign');

// User Film Uploads
Route::get('user/films', 'UserFilmController@index');
Route::get('user/films/upload', 'UserFilmController@create');
Route::get('user/films/{id}/edit', 'UserFilmController@edit');
Route::get('user/films/find_imdb_movie', 'UserFilmController@findImdbMovie');
Route::post('user/films/store', 'UserFilmController@store');
Route::put('user/films/{id}', 'UserFilmController@update');
Route::post('user/films/{id}/update', 'UserFilmController@update');
Route::delete('user/films/{id}/delete', 'UserFilmController@destroy');
Route::post('user/films/{id}/delete', 'UserFilmController@destroy'); // fallback for non-JS

// Video Editor
Route::get('user/editor', 'VideoEditorController@index');
Route::get('user/editor/create', 'VideoEditorController@create');
Route::post('user/editor/store', 'VideoEditorController@store');
Route::get('user/editor/{id}', 'VideoEditorController@edit');
Route::post('user/editor/{id}/save', 'VideoEditorController@saveTimeline');
Route::post('user/editor/{id}/upload-clip', 'VideoEditorController@uploadClip');
Route::post('user/editor/{id}/delete-clip', 'VideoEditorController@deleteClip');
Route::post('user/editor/{id}/export', 'VideoEditorController@exportProject');
Route::get('user/editor/{id}/export-status', 'VideoEditorController@exportStatus');
Route::get('user/editor/{id}/download', 'VideoEditorController@downloadExport');
Route::delete('user/editor/{id}/delete', 'VideoEditorController@destroy');
Route::post('user/editor/{id}/delete', 'VideoEditorController@destroy');

// Reel2Reel Cloud Sync & Recovery API Endpoints
Route::get('user/editor/api/current', 'VideoEditorController@apiCurrentProject');
Route::post('user/editor/api/sync', 'VideoEditorController@apiSyncProject');
Route::get('user/editor/api/projects', 'VideoEditorController@apiListProjects');
Route::get('user/editor/api/load/{id}', 'VideoEditorController@apiLoadProject');
Route::post('user/editor/api/delete/{id}', 'VideoEditorController@apiDeleteProject');

// User Job Listings
Route::get('user/jobs', 'UserJobController@index');
Route::get('user/jobs/create', 'UserJobController@create');
Route::post('user/jobs/store', 'UserJobController@store');
Route::get('user/jobs/show/{id}', 'UserJobController@show');
Route::get('user/jobs/edit/{id}', 'UserJobController@edit');
Route::post('user/jobs/update/{id}', 'UserJobController@update');
Route::get('user/jobs/delete/{id}', 'UserJobController@destroy');

// User News Tickers
Route::get('user/news_tickers', 'UserNewsTickerController@index');
Route::get('user/news_tickers/create', 'UserNewsTickerController@create');
Route::post('user/news_tickers/store', 'UserNewsTickerController@store');

// User Live Broadcasts
Route::get('user/live_broadcasts', 'UserLiveBroadcastController@index');
Route::get('user/cinemeet', 'UserLiveBroadcastController@index');
Route::get('user/live_broadcasts/create', 'UserLiveBroadcastController@create');
Route::post('user/live_broadcasts/create', 'UserLiveBroadcastController@store');
Route::post('user/live_broadcasts/update/{id}', 'UserLiveBroadcastController@updateRoom');
Route::get('meeting/join/{roomId}', 'MeetingJoinController@join');

// User WhatsApp Web & Campaigns
Route::get('user/whatsapp', 'UserWhatsappController@index');
Route::get('user/whatsapp/status', 'UserWhatsappController@status');
Route::post('user/whatsapp/connect', 'UserWhatsappController@connect');
Route::get('user/whatsapp/qr', 'UserWhatsappController@qr');
Route::post('user/whatsapp/logout', 'UserWhatsappController@logoutSession');
Route::post('user/whatsapp/send-test', 'UserWhatsappController@sendTestMessage');
Route::get('user/whatsapp/lists', 'UserWhatsappController@lists');
Route::post('user/whatsapp/lists/save', 'UserWhatsappController@saveList');
Route::get('user/whatsapp/lists/{id}/contacts', 'UserWhatsappController@contacts');
Route::post('user/whatsapp/lists/{id}/contacts/save', 'UserWhatsappController@saveContact');
Route::post('user/whatsapp/lists/{id}/contacts/import', 'UserWhatsappController@importContacts');
Route::get('user/whatsapp/lists/sample-file', 'UserWhatsappController@downloadSampleContactsFile');
Route::get('user/whatsapp/lists/{list_id}/contacts/delete/{contact_id}', 'UserWhatsappController@deleteContact');
Route::get('user/whatsapp/campaigns', 'UserWhatsappController@campaigns');
Route::get('user/whatsapp/campaigns/create', 'UserWhatsappController@campaignForm');
Route::get('user/whatsapp/campaigns/edit/{id}', 'UserWhatsappController@campaignForm');
Route::post('user/whatsapp/campaigns/save', 'UserWhatsappController@saveCampaign');
Route::get('user/whatsapp/campaigns/{id}', 'UserWhatsappController@showCampaign');
Route::post('user/whatsapp/campaigns/{id}/launch', 'UserWhatsappController@launchCampaign');
Route::post('user/whatsapp/campaigns/{id}/pause', 'UserWhatsappController@pauseCampaign');
Route::post('user/whatsapp/campaigns/{id}/resume', 'UserWhatsappController@resumeCampaign');

// Reel2Reel Video Editor Routes
Route::get('user/editor', function () {
    if (!\Illuminate\Support\Facades\Auth::check()) {
        return redirect('login');
    }
    $filePath = public_path('reel2reel/index.html');
    if (file_exists($filePath)) {
        return response()->file($filePath);
    }
    return redirect('reel2reel/');
});

Route::get('reel2reel', function () {
    if (!\Illuminate\Support\Facades\Auth::check()) {
        return redirect('login');
    }
    $filePath = public_path('reel2reel/index.html');
    if (file_exists($filePath)) {
        return response()->file($filePath);
    }
    return redirect('/');
});

Route::get('membership_plan', 'UserController@membership_plan');
Route::get('payment_method/{plan_id}', 'UserController@payment_method');
Route::post('subscription_register', 'UserController@subscription_register');

Route::post('paypal/pay', 'PaypalController@paypal_pay');
Route::get('paypal/success', 'PaypalController@paypal_success');
Route::get('paypal/fail', 'PaypalController@paypal_fail');


Route::get('stripe/pay', 'StripeController@stripe_pay');
Route::get('stripe/success', 'StripeController@stripe_success');
Route::get('stripe/fail', 'StripeController@stripe_fail');

Route::post('razorpay_get_order_id', 'RazorpayController@get_order_id');
Route::post('razorpay-success', 'RazorpayController@payment_success');

Route::post('pay', 'PaystackController@redirectToGateway')->name('pay');
Route::get('payment/callback', 'PaystackController@handleGatewayCallback');

Route::post('payu_success', 'PayuController@payu_success');
Route::post('payu_fail', 'PayuController@payu_fail');

Route::post('instamojo/pay', 'InstamojoController@instamojo_pay');
Route::get('instamojo/success', 'InstamojoController@instamojo_success');

Route::post('mollie/pay', 'MollieController@mollie_pay');
Route::get('mollie/success', 'MollieController@mollie_success');
Route::get('mollie/fail', 'MollieController@mollie_fail');

Route::post('flutterwave/pay', 'FlutterwaveController@flutterwave_pay');
Route::get('flutterwave/success', 'FlutterwaveController@flutterwave_success');

Route::get('paytm/pay', 'PaytmController@paytm_pay');
Route::post('paytm/success', 'PaytmController@paytm_success');

Route::post('cashfree/get_cashfree_session_id', 'CashfreeController@get_cashfree_session_id');
Route::get('cashfree/success', 'CashfreeController@cashfree_success');

Route::get('coingate/pay', 'CoingateController@coingate_pay');
Route::get('coingate/success', 'CoingateController@coingate_success');
Route::get('coingate/fail', 'CoingateController@coingate_fail');


Route::get('language/series', 'LanguageController@series_language');
Route::get('language/series/{slug}', 'LanguageController@series_by_language');
Route::get('language/movies', 'LanguageController@movies_language');
Route::get('language/movies/{slug}', 'LanguageController@movies_by_language');



Route::get('genres/series', 'GenresController@series_genres');
Route::get('genres/series/{slug}', 'GenresController@series_by_genres');
Route::get('genres/movies', 'GenresController@movies_genres');
Route::get('genres/movies/{slug}', 'GenresController@movies_by_genres');


Route::get('actors/{slug}/{id}', 'ActorDirectorController@actor_details');
Route::get('directors/{slug}/{id}', 'ActorDirectorController@director_details');

Route::get('page/{slug}', 'PagesController@get_page');
Route::post('contact_send', 'PagesController@contact_send');

Route::get('search', 'IndexController@search');
Route::get('search_elastic', 'IndexController@search_elastic');

Route::get('password/email', 'Auth\ForgotPasswordController@forget_password');
Route::post('password/email', 'Auth\ForgotPasswordController@forget_password_submit');
Route::get('password/reset/{token}', 'Auth\ForgotPasswordController@reset_password');
Route::post('password/reset', 'Auth\ForgotPasswordController@reset_password_submit');

Route::get('delete_account', 'UserController@delete_account');
Route::post('delete_account_verify', 'UserController@delete_account_verify');

Route::get('sitemap.xml', 'IndexController@sitemap');
Route::get('sitemap-misc.xml', 'IndexController@sitemap_misc');
Route::get('sitemap-movies.xml', 'IndexController@sitemap_movies');
Route::get('sitemap-show.xml', 'IndexController@sitemap_show');
Route::get('sitemap-sports.xml', 'IndexController@sitemap_sports');
Route::get('sitemap-livetv.xml', 'IndexController@sitemap_livetv');


Route::get('ajax/get_news_content', 'MoviesController@getNewsContent');


Route::get('watchlist/add', 'UserController@watchlist_add');
Route::get('watchlist/remove', 'UserController@watchlist_remove');


// Live Chat Public Widget Routes
Route::get('/livechat/messages', [ChatController::class, 'fetchWidgetMessages'])->name('livechat.messages');
Route::post('/livechat/send', [ChatController::class, 'sendWidgetMessage'])->name('livechat.send');
Route::get('/livechat/unread', [ChatController::class, 'getWidgetUnread'])->name('livechat.unread');
Route::post('/livechat/typing', [ChatController::class, 'widgetTyping'])->name('livechat.typing');

Route::middleware('auth')->group(function () {
    Route::get('/messages', [ChatController::class, 'index'])->name('chat.index');
    Route::get('/admin/messages', [ChatController::class, 'index'])->name('admin.chat.index');
    Route::get('/admin/livechat/conversations', [ChatController::class, 'getAdminConversations'])->name('admin.livechat.conversations');
    Route::get('/admin/livechat/thread', [ChatController::class, 'getAdminThread'])->name('admin.livechat.thread');
    Route::post('/admin/livechat/reply', [ChatController::class, 'sendAdminReply'])->name('admin.livechat.reply');
    Route::post('/admin/livechat/typing', [ChatController::class, 'adminTyping'])->name('admin.livechat.typing');
    Route::post('/admin/livechat/delete_thread', [ChatController::class, 'deleteAdminThread'])->name('admin.livechat.delete_thread');
    Route::post('/chat', [ChatController::class, 'store'])->name('chat.store');
    Route::get('/chat/messages/{userId}', [ChatController::class, 'fetchMessages'])->name('chat.fetchMessages');
    Route::post('movie-videos/{video_id}/like', 'MoviesController@like')->name('movie-videos.like');
    Route::post('movie-videos/{video_id}/unlike', 'MoviesController@unlike')->name('movie-videos.unlike');
});




Route::post('apply_coupon_code', 'UserController@apply_coupon_code');

//For App Only
Route::any('app_payu_success', function () {
    return view('app.app_payu_success');
});

Route::any('app_payu_failed', function () {
    return view('app.app_payu_failed');
});

Route::any('app_coingate_success', function () {
    return view('app.app_success');
});

Route::any('app_coingate_failed', function () {
    return view('app.app_failed');
});

Route::any('app_mollie_success', function () {
    return view('app.app_success');
});

Route::any('app_mollie_failed', function () {
    return view('app.app_failed');
});


//Clear Cache
Route::get('/clear-cache', function () {
    $exitCode = Artisan::call('cache:clear');

    $clearCache = Artisan::call('cache:clear');
    echo "Cache cleared. \r\n";

    $setCache = Artisan::call('config:cache');
    echo "Cache configured. \r\n";

    $exitCode = Artisan::call('view:clear');

    echo "View cache cleared. \r\n";

    return '<h1>Cache facade value cleared</h1>';
});


Route::get('/backup', function () {
    $exitCode = Artisan::call('backup:run');
    return '<h1>Backup</h1>';
});


Route::get('/maintenance_down', function () {
    $exitCode = \Artisan::call('down --secret="1630542a-246b-4b66-afa1-dd72a4c43515"');
    return '<h1>Site Down</h1>';
});

Route::get('/maintenance_up', function () {
    $exitCode = \Artisan::call('up');
    return '<h1>Site Up</h1>';
});

// Auto-deploy route
Route::get('/deploy-auto-pull', function () {
    if (request('key') !== 'cw_deploy_secret_9988776655') {
        return response('Unauthorized', 403);
    }
    chdir(base_path());
    $git = shell_exec('git pull origin master 2>&1');
    $view = shell_exec('php artisan view:clear 2>&1');
    return response("<pre>=== GIT PULL ===\n{$git}\n=== VIEW CLEAR ===\n{$view}</pre>", 200);
});

// Game Remote Control Routes
Route::prefix('game')->group(function () {
    Route::get('/remote-control', [GameRoomController::class, 'showRemoteControl'])->name('game.remote');
    Route::post('/generate-room', [GameRoomController::class, 'generateRoomCode'])->name('game.generate');
    Route::post('/verify-room', [GameRoomController::class, 'verifyRoomCode'])->name('game.verify');
    Route::post('/control', [GameRoomController::class, 'sendControl'])->name('game.control');
    Route::get('/controls', [GameRoomController::class, 'getControls'])->name('game.controls');

    // Watermelon Leaderboard
    Route::post('/watermelon/score', [GameRoomController::class, 'submitScore'])->name('game.watermelon.score');
    Route::get('/watermelon/leaderboard', [GameRoomController::class, 'getLeaderboard'])->name('game.watermelon.leaderboard');
});
