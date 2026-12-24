<?php

namespace App\Http\Controllers;

use Auth;
use App\User;
use App\Slider;
use App\Series;
use App\Movies;
use App\HomeSection;
use App\SubscriptionPlan;
use App\Transactions;
use App\Watchlist;
use App\Coupons;
use App\UsersDeviceHistory;


use Illuminate\Http\Request;

use App\Http\Requests;
use App\Http\Controllers\Controller;
use App\RecentlyWatched;
use Illuminate\Support\Facades\DB;
use Intervention\Image\Facades\Image;
use Illuminate\Support\Str;
use Session;
use Illuminate\Support\Facades\Hash;

class UserController extends Controller
{

    public function dashboard()
    {
        if (!Auth::check()) {
            $user = null;
            $transactions_list = collect();
            $recently_watched = collect();
            $currentPlan = null;
            $dashboardFeatureLinks = [];

            return view('pages.user.dashboard', compact('user', 'transactions_list', 'recently_watched', 'currentPlan', 'dashboardFeatureLinks'));
        }

        if(Auth::user()->usertype=='Admin' or Auth::user()->usertype=='Moderator')
        {
            return redirect('admin/dashboard');
        }

        $user_id=Auth::user()->id;
        $user = User::findOrFail($user_id);
        if (Auth::check()) {
            $current_user_id = Auth::User()->id;

            if (getcong('menu_movies') == 0 and getcong('menu_shows') == 0) {
                $recently_watched = RecentlyWatched::where('user_id', $current_user_id)->where('video_type', '!=', 'Movies')->where('video_type', '!=', 'Episodes')->orderby('id', 'DESC')->get();
            } else if (getcong('menu_sports') == 0 and getcong('menu_livetv') == 0) {
                $recently_watched = RecentlyWatched::where('user_id', $current_user_id)->where('video_type', '!=', 'Sports')->where('video_type', '!=', 'LiveTV')->orderby('id', 'DESC')->get();
            } else if (getcong('menu_livetv') == 0) {
                $recently_watched = RecentlyWatched::where('user_id', $current_user_id)->where('video_type', '!=', 'LiveTV')->orderby('id', 'DESC')->get();
            } else if (getcong('menu_sports') == 0) {
                $recently_watched = RecentlyWatched::where('user_id', $current_user_id)->where('video_type', '!=', 'Sports')->orderby('id', 'DESC')->get();
            } else if (getcong('menu_movies') == 0) {
                $recently_watched = RecentlyWatched::where('user_id', $current_user_id)->where('video_type', '!=', 'Movies')->orderby('id', 'DESC')->get();
            } else if (getcong('menu_shows') == 0) {
                $recently_watched = RecentlyWatched::where('user_id', $current_user_id)->where('video_type', '!=', 'Episodes')->orderby('id', 'DESC')->get();
            } else {
                $recently_watched = RecentlyWatched::where('user_id', $current_user_id)->orderby('id', 'DESC')->get();
            }
        } else {
            $recently_watched = array();
        }
        $transactions_list = Transactions::where('user_id',$user_id)->orderBy('id','DESC')->paginate(10);
        $currentPlan = null;
        $planFeatureKeys = [];

        if (!empty($user->plan_id)) {
            $currentPlan = SubscriptionPlan::find($user->plan_id);
            if ($currentPlan) {
                $planFeatureKeys = $currentPlan->getEffectiveFeatureKeys();
            }
        }

        $dashboardFeatureLinks = [];
        $featureLinkConfig = [
            'watch_content' => [
                'title' => 'Watch Content',
                'url' => URL('/'),
                'icon' => 'fa fa-play-circle',
            ],
            'donate_to_projects' => [
                'title' => 'Donate to Projects',
                'url' => getcong('donation_link') ? stripslashes(getcong('donation_link')) : 'javascript:void(0);',
                'icon' => 'fa fa-heart',
            ],
            'play_games' => [
                'title' => 'Play Games',
                'url' => URL('game/remote-control'),
                'icon' => 'fa fa-gamepad',
            ],
            'basic_user_account' => [
                'title' => 'Basic User Account',
                'url' => URL('dashboard'),
                'icon' => 'fa fa-user-circle',
            ],
            'personal_profile_page' => [
                'title' => 'Personal Profile Page',
                'url' => URL('profile'),
                'icon' => 'fa fa-id-card',
            ],
            'film_uploads' => [
                'title' => 'Film Uploads',
                'url' => URL('user/films/upload'),
                'icon' => 'fa fa-upload',
            ],
            'promotion_services' => [
                'title' => 'Promotion Services',
                'url' => URL('promotions'),
                'icon' => 'fa fa-bullhorn',
            ],
            'deal_plus_access' => [
                'title' => 'Deal Plus Access',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-handshake-o',
            ],
            'crowdfunding_link_sharing' => [
                'title' => 'Crowdfunding Link Sharing',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-link',
            ],
            'website_link_sharing' => [
                'title' => 'Website Link Sharing',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-globe',
            ],
            'photo_gallery' => [
                'title' => 'Photo Gallery',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-image',
            ],
            'project_showcase_page' => [
                'title' => 'Project Showcase Page',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-film',
            ],
            'film_project_space' => [
                'title' => 'Film Project Space',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-folder-open',
            ],
            'film_editing_access' => [
                'title' => 'Film Editing Access',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-cut',
            ],
            'colour_grading_access' => [
                'title' => 'Colour Grading Access',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-adjust',
            ],
            'advanced_film_showcase' => [
                'title' => 'Advanced Film Showcase',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-star',
            ],
            'pro_creator_tools' => [
                'title' => 'Pro Creator Tools',
                'url' => 'javascript:void(0);',
                'icon' => 'fa fa-wrench',
            ],
            'extended_media_uploads' => [
                'title' => 'Extended Media Uploads',
                'url' => URL('user/films/upload'),
                'icon' => 'fa fa-cloud-upload',
            ],
            'priority_promotion' => [
                'title' => 'Priority Promotion',
                'url' => URL('promotions'),
                'icon' => 'fa fa-rocket',
            ],
            'job_listing' => [
                'title' => 'Job Listing',
                'url' => URL('user/jobs'),
                'icon' => 'fa fa-briefcase',
            ],
        ];

        foreach ($featureLinkConfig as $featureKey => $linkConfig) {
            if (in_array($featureKey, $planFeatureKeys, true)) {
                $dashboardFeatureLinks[] = $linkConfig;
            }
        }

        return view('pages.user.dashboard',compact('user','transactions_list','recently_watched','currentPlan','dashboardFeatureLinks'));
    }

    public function syndicateSso()
    {
        if (!Auth::check()) {
            return redirect('login');
        }

        $user = Auth::user();
        $syndicateBase = rtrim((string) env('SYNDICATE_URL', 'https://syndicate.cineworm.org'), '/');

        if (method_exists($user, 'hasFeature') && !$user->hasFeature('deal_plus_access')) {
            \Session::flash('error_flash_message', 'Please upgrade your plan to access Syndicate.');
            return redirect('membership_plan');
        }

        $secret = (string) env('SYNDICATE_SSO_SECRET', '');
        if ($secret === '') {
            return redirect($syndicateBase . '/en');
        }

        $payload = [
            'email' => strtolower(trim((string) $user->email)),
            'name'  => trim((string) ($user->name ?? '')) ?: explode('@', (string) $user->email)[0],
            'ts'    => time(),
        ];

        $data = rtrim(strtr(base64_encode(json_encode($payload)), '+/', '-_'), '=');
        $sig = hash_hmac('sha256', $data, $secret);

        return redirect($syndicateBase . '/en/sso-login?data=' . urlencode($data) . '&sig=' . urlencode($sig));
    }

    public function profile()
    {

        if (!Auth::check()) {
            $user = null;
            $transactions_list = collect();
            $recently_watched = collect();
            $currentPlan = null;
            $dashboardFeatureLinks = [];

            return view('pages.user.dashboard', compact('user', 'transactions_list', 'recently_watched', 'currentPlan', 'dashboardFeatureLinks'));
        }

        // if(Auth::User()->usertype=="Admin")
        // {
        //     return redirect('admin');
        // }

        $user_id=Auth::user()->id;
        $user = User::findOrFail($user_id);

        return view('pages.user.profile',compact('user'));
    }


    public function editprofile(Request $request)
    {

        $id=Auth::user()->id;
        $user = User::findOrFail($id);

        $data =  \Request::except(array('_token'));

        $rule=array(
                'name' => 'required',
                'email' => ['required', 'email', 'max:255', User::uniqueEmailRule($id)],
                'user_image' => 'mimes:jpg,jpeg,gif,png'
                 );

         $validator = \Validator::make($data,$rule);

            if ($validator->fails())
            {
                    return redirect()->back()->withErrors($validator->messages());
            }


        $inputs = $request->all();

        $icon = $request->file('user_image');


        if($icon){

            \File::delete(public_path('/upload/').$user->user_image);

            //$tmpFilePath = public_path().'/upload/';
            $tmpFilePath = public_path('/upload/');

            $hardPath =  Str::slug($inputs['name'], '-').'-'.md5(time());

            $img = Image::make($icon);

            $img->fit(250, 250)->save($tmpFilePath.$hardPath.'-b.jpg');

            $user->user_image = $hardPath.'-b.jpg';
        }


        $user->name = $inputs['name'];
        $user->email = $inputs['email'];
        $user->phone = $inputs['phone'];
        $user->user_address = $inputs['user_address'];
        // $user->funding_url = $inputs['funding_url'];

        if($inputs['password'])
        {
            $user->password = bcrypt($inputs['password']);
        }

        $user->save();

        Session::flash('flash_message', trans('words.successfully_updated'));

        return redirect()->back();


    }

    public function phone_update(Request $request)
    {
        $id=Auth::user()->id;
        $user = User::findOrFail($id);

        $data =  \Request::except(array('_token'));

        $rule=array(
                'phone' => 'required'
                 );

         $validator = \Validator::make($data,$rule);

            if ($validator->fails())
            {
                    return redirect()->back()->withErrors($validator->messages());
            }


        $inputs = $request->all();

        $user->phone = $inputs['phone'];

        $user->save();

        Session::flash('flash_message', trans('words.successfully_updated'));

        return redirect()->back();
    }

    public function membership_plan()
    {

        if(Auth::check())
       {
            if(Auth::User()->usertype=="Admin" OR Auth::User()->usertype=="Sub_Admin")
            {
                return redirect('admin');
            }

        }


        $plan_list = SubscriptionPlan::active()->orderBy('id')->get();

        return view('pages.payment.plan',compact('plan_list'));
    }

    public function payment_method($plan_id)
    {
        $plan_info = SubscriptionPlan::active()->where('id',$plan_id)->first();

        if(!$plan_info)
        {
            \Session::flash('flash_message', 'Select plan!');
            return redirect('membership_plan');
        }

        Session::put('plan_id', $plan_id);

        if(Session::get('coupon_percentage'))
        {
            //If coupon used
            $discount_price_less =  $plan_info->plan_price * Session::get('coupon_percentage') / 100;
        }
        else
        {
            //If no coupon used
            $discount_price_less = 0;
        }

        if(!Auth::check())
        {
            Session::put('redirect_to_after_login', 'payment_method/' . $plan_id);
            return view('pages.payment.payment_method',compact('plan_info','discount_price_less'));
        }

        if(Auth::User()->usertype=="Admin" OR Auth::User()->usertype=="Sub_Admin")
        {
            return redirect('admin');
        }

        // Paid subscribers must not be able to accidentally downgrade to the Free plan.
        $currentUserPlan = Auth::User()->plan_id
            ? SubscriptionPlan::find(Auth::User()->plan_id)
            : null;

        if ($currentUserPlan && (float) $currentUserPlan->plan_price > 0 && (float) $plan_info->plan_price <= 0) {
            Session::flash('error', 'Your paid subscription is still active. The Free plan cannot replace it.');
            return redirect('membership_plan');
        }

        //For free plan
        if($plan_info->plan_price <=0)
        {
            $plan_days=$plan_info->plan_days;
            $plan_amount=$plan_info->plan_price;

            $currency_code=getcong('currency_code')?getcong('currency_code'):'USD';

            $user_id=Auth::user()->id;
            $user = User::findOrFail($user_id);

            $user->plan_id = $plan_id;
            $user->start_date = strtotime(date('m/d/Y'));
            $user->exp_date = strtotime(date('m/d/Y', strtotime("+$plan_days days")));

            $user->plan_amount = $plan_amount;
            //$user->subscription_status = 0;
            $user->save();


            $payment_trans = new Transactions;

            $payment_trans->user_id = Auth::user()->id;
            $payment_trans->email = Auth::user()->email;
            $payment_trans->plan_id = $plan_id;
            $payment_trans->gateway = 'NA';
            $payment_trans->payment_amount = $plan_amount;
            $payment_trans->payment_id = '-';
            $payment_trans->date = strtotime(date('m/d/Y H:i:s'));
            $payment_trans->save();

            Session::flash('plan_id',Session::get('plan_id'));

            \Session::flash('success',trans('words.payment_success'));
             return redirect('dashboard');
        }

        Session::flash('razorpay_order_id',Session::get('razorpay_order_id'));

        return view('pages.payment.payment_method',compact('plan_info','discount_price_less'));
    }

    public function subscription_register(Request $request)
    {
        $inputs = $request->all();
        $plan_id = $request->input('plan_id', Session::get('plan_id'));

        $rule = array(
            'username' => 'nullable|string|max:255',
            'name' => 'nullable|string|max:255',
            'email' => ['required', 'email', 'max:200', User::uniqueEmailRule()],
            'password' => 'required|confirmed|min:8',
            'password_confirmation' => 'required'
        );

        if (getcong('recaptcha_on_signup')) {
            $rule['g-recaptcha-response'] = 'required';
        }

        $validator = \Validator::make($inputs, $rule);

        if ($validator->fails()) {
            return redirect()->back()->withInput()->withErrors($validator->messages());
        }

        //check reCaptcha
        if (getcong('recaptcha_on_signup') && !empty($inputs['g-recaptcha-response'])) {
            $recaptcha_response = $inputs['g-recaptcha-response'];
            $ch = curl_init();
            curl_setopt($ch, CURLOPT_URL, "https://www.google.com/recaptcha/api/siteverify");
            curl_setopt($ch, CURLOPT_HEADER, 0);
            curl_setopt($ch, CURLOPT_RETURNTRANSFER, 1);
            curl_setopt($ch, CURLOPT_POST, 1);
            curl_setopt($ch, CURLOPT_POSTFIELDS, [
                'secret' => getcong('recaptcha_secret_key'),
                'response' => $recaptcha_response,
                'remoteip' => $_SERVER['REMOTE_ADDR']
            ]);
            $resp = json_decode(curl_exec($ch));
            curl_close($ch);

            if (!$resp || $resp->success != true) {
                \Session::flash('error_flash_message', 'Captcha timeout or duplicate');
                return redirect()->back()->withInput();
            }
        }

        $username = trim($inputs['username'] ?? $inputs['name'] ?? '');
        if ($username === '') {
            $username = explode('@', $inputs['email'])[0];
        }

        $user = new User;
        $user->usertype = 'User';
        $user->name = $username;
        $user->email = $inputs['email'];
        $user->password = bcrypt($inputs['password']);
        $user->phone = null;
        $user->save();

        assignDefaultSignupPlanToUser($user);

        // Send Email Verification
        \App\Http\Controllers\Auth\EmailVerificationController::sendVerificationEmail($user);

        Auth::login($user);

        Session::flash('flash_message', 'Account registered! Please select your payment method below.');

        if ($plan_id) {
            Session::put('plan_id', $plan_id);
            return redirect('payment_method/' . $plan_id);
        }

        return redirect('membership_plan');
    }

    public function my_watchlist()
    {
        if (!Auth::check()) {
            $user = null;
            $transactions_list = collect();
            $recently_watched = collect();
            $currentPlan = null;
            $dashboardFeatureLinks = [];

            return view('pages.user.dashboard', compact('user', 'transactions_list', 'recently_watched', 'currentPlan', 'dashboardFeatureLinks'));
        }

        $user_id = Auth::user()->id;

        if(getcong('menu_movies')==0 AND getcong('menu_shows')==0)
        {
            $my_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','!=','Movies')->where('post_type','!=','Shows')->orderby('id','DESC')->get();
        }
        else if(getcong('menu_sports')==0 AND getcong('menu_livetv')==0)
        {
            $my_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','!=','Sports')->where('post_type','!=','LiveTV')->orderby('id','DESC')->get();
        }
        else if(getcong('menu_sports')==0)
        {
            $my_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','!=','Sports')->orderby('id','DESC')->get();
        }
        else if(getcong('menu_livetv')==0)
        {
            $my_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','!=','LiveTV')->orderby('id','DESC')->get();
        }
        else if(getcong('menu_movies')==0)
        {
            $my_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','!=','Movies')->orderby('id','DESC')->get();
        }
        else if(getcong('menu_shows')==0)
        {
            $my_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','!=','Shows')->orderby('id','DESC')->get();
        }
        else
        {
            $my_watchlist = Watchlist::where('user_id',$user_id)->orderby('id','DESC')->get();
        }

        $movies_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','=','Movies')->orderby('id','DESC')->get();

        $shows_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','=','Shows')->orderby('id','DESC')->get();

        $sports_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','=','Sports')->orderby('id','DESC')->get();

        $livetv_watchlist = Watchlist::where('user_id',$user_id)->where('post_type','=','LiveTV')->orderby('id','DESC')->get();


        return view('pages.user.watchlist',compact('movies_watchlist','shows_watchlist','sports_watchlist','livetv_watchlist'));

    }

    public function watchlist_add()
    {
        if (!Auth::check()) {
            $user = null;
            $transactions_list = collect();
            $recently_watched = collect();
            $currentPlan = null;
            $dashboardFeatureLinks = [];

            return view('pages.user.dashboard', compact('user', 'transactions_list', 'recently_watched', 'currentPlan', 'dashboardFeatureLinks'));
        }

        $watch_obj = new Watchlist;

        $watch_obj->user_id = Auth::user()->id;
        $watch_obj->post_id = $_GET['post_id'];
        $watch_obj->post_type = $_GET['post_type'];
        $watch_obj->save();

        \Session::flash('flash_message', trans('words.add_watchlist_msg'));

        return redirect()->back();
    }

    public function watchlist_remove()
    {
            if (!Auth::check()) {
            $user = null;
            $transactions_list = collect();
            $recently_watched = collect();
            $currentPlan = null;
            $dashboardFeatureLinks = [];

            return view('pages.user.dashboard', compact('user', 'transactions_list', 'recently_watched', 'currentPlan', 'dashboardFeatureLinks'));
        }

            $user_id = Auth::user()->id;

            $watch_obj = Watchlist::where('user_id', $user_id)->where('post_id', $_GET['post_id'])->where('post_type', $_GET['post_type'])->delete();

            \Session::flash('flash_message', trans('words.remove_watchlist_msg'));

            return redirect()->back();
    }


    public function apply_coupon_code(Request $request)
    {

        if (!Auth::check()) {
            $user = null;
            $transactions_list = collect();
            $recently_watched = collect();
            $currentPlan = null;
            $dashboardFeatureLinks = [];

            return view('pages.user.dashboard', compact('user', 'transactions_list', 'recently_watched', 'currentPlan', 'dashboardFeatureLinks'));
        }

        $data =  \Request::except(array('_token'));

        $inputs = $request->all();

        $user_id=Auth::user()->id;
        $user = User::findOrFail($user_id);
        $user_email= $user->email;

        $coupon_code=$inputs['coupon_code'];
        $today_date=strtotime(date('m/d/Y'));

        //check already used or not
        $trans_info = Transactions::where('coupon_code',$coupon_code)->where('user_id',$user_id)->first();

        //dd($trans_info);
        //exit;

        if($trans_info!="")
        {
            Session::flash('coupon_code',Session::get('coupon_code'));
            Session::flash('coupon_percentage',Session::get('coupon_percentage'));

            \Session::flash('error', trans('words.already_used_coupon_msg'));
             return \Redirect::back();
        }


        $coupon_info = Coupons::where('coupon_code',$coupon_code)->first();

        //dd($coupon_info);exit;
       if($coupon_info)
       {
            $coupon_code=$coupon_info->coupon_code;
            $coupon_exp_date=$coupon_info->coupon_exp_date;
            $coupon_status=$coupon_info->status;
            $coupon_user_limit=$coupon_info->coupon_user_limit;
            $coupon_used=$coupon_info->coupon_used;
            $coupon_percentage=$coupon_info->coupon_percentage;


          if($coupon_status==0)
          {
              \Session::flash('error', trans('words.coupon_disabled_msg'));
               return \Redirect::back();
          }

          if($coupon_exp_date < $today_date)
          {
              \Session::flash('error', trans('words.coupon_expired_msg'));
               return \Redirect::back();
          }

          if($coupon_user_limit <= $coupon_used)
          {
              \Session::flash('error', trans('words.coupon_limit_reached_msg'));
               return \Redirect::back();
          }


           Session::put('coupon_code', $coupon_code);
           Session::put('coupon_percentage', $coupon_percentage);

            //Update Counpon Used
            $coupon_id=$coupon_info->id;
            $coupon_obj = Coupons::findOrFail($coupon_id);
            $coupon_obj->increment('coupon_used');
            $coupon_obj->save();

          \Session::flash('success', trans('words.coupon_applied_successfully_msg'));
          return \Redirect::back();
        }
        else
        {
            \Session::flash('error', trans('words.coupon_wrong_msg'));
            return \Redirect::back();
        }
    }

    public function account_delete()
    {

        if (!Auth::check()) {
            $user = null;
            $transactions_list = collect();
            $recently_watched = collect();
            $currentPlan = null;
            $dashboardFeatureLinks = [];

            return view('pages.user.dashboard', compact('user', 'transactions_list', 'recently_watched', 'currentPlan', 'dashboardFeatureLinks'));
        }

        $user_id=Auth::user()->id;
        $user = User::findOrFail($user_id);

        $user_name=$user->name;
        $user_email=$user->email;

        //Change Status
        $user_obj = User::findOrFail($user_id);
        $user_obj->status=0;
        $user_obj->save();

        //Delete session file
        $user_session_name=Session::getId();
        \Session::getHandler()->destroy($user_session_name);

        $user_device_obj = UsersDeviceHistory::where('user_id',$user_id)->where('user_session_name',$user_session_name);
        $user_device_obj->delete();

        $user->delete();

        Auth::logout();

        //Account Delete Email

        if(getenv("MAIL_USERNAME"))
        {

            $data_email = array(
                'name' => $user_name,
                'email' => $user_email
                );

            \Mail::send('emails.account_delete', $data_email, function($message) use ($user_name,$user_email){
                $message->to($user_email, $user_name)
                ->from(getcong('site_email'), getcong('site_name'))
                ->subject(trans('words.user_dlt_email_subject'));
            });
        }

        $response['status'] = 1;

        echo json_encode($response);
        exit;
    }

    public function delete_account()
    {
        return view('pages.user.delete_account');
    }

    public function delete_account_verify(Request $request)
    {
        $data =  \Request::except(array('_token'));

        $inputs = $request->all();

        $rule=array(
                'email' => 'required|email',
                'password' => 'required'
                 );

         $validator = \Validator::make($data,$rule,$messages = ['required' => 'The :attribute field is required.',]);

        if ($validator->fails())
        {
                return redirect()->back()->withErrors($validator->messages());
        }

        $email = $inputs['email'];
        $password = $inputs['password'];

        $user_info = User::where('email',$email)->first();

        if (!empty($user_info) && Hash::check($password, $user_info['password']))
        {
            $user_id=$user_info->id;

             //Change Status
             $user_obj = User::findOrFail($user_id);
             $user_obj->status=0;
             $user_obj->save();

            $user = User::findOrFail($user_id);

            $user_name=$user->name;
            $user_email=$user->email;

            \Auth::attempt(['email' => $user->email, 'password' => null]);

            //Delete session file
            $user_session_name=Session::getId();
            \Session::getHandler()->destroy($user_session_name);

            $user_device_obj = UsersDeviceHistory::where('user_id',$user_id)->where('user_session_name',$user_session_name);
            $user_device_obj->delete();

            $user->delete();

            Auth::logout();

            //Account Delete Email

            if(getenv("MAIL_USERNAME"))
            {
                $data_email = array(
                    'name' => $user_name,
                    'email' => $user_email
                    );

                \Mail::send('emails.account_delete', $data_email, function($message) use ($user_name,$user_email){
                    $message->to($user_email, $user_name)
                    ->from(getcong('site_email'), getcong('site_name'))
                    ->subject(trans('words.user_dlt_email_subject'));
                });
            }

            \Session::flash('flash_message', trans('words.user_dlt_success'));
            return redirect('login');

        }
        else
        {
            Session::flash('flash_error', trans('words.email_password_invalid'));
            return redirect()->back()->withErrors($validator->messages());
        }
    }

}
