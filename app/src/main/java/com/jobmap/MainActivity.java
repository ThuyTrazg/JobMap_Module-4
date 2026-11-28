
package com.jobmap;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.jobmap.application.ApplicationFragment;
import com.jobmap.core.session.SessionManager;
import com.jobmap.notification.JobMapMessagingService;
import com.jobmap.notification.JobMapNotifications;
import com.jobmap.notification.NotificationFragment;
import com.jobmap.ai.RecommendFragment;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_POST_NOTIFICATIONS = 100;
    private static final String NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked";
    public static final int TAB_EMP_HOME = 0;
    public static final int TAB_EMP_JOBS = 1;
    public static final int TAB_EMP_APPLICANTS = 2;
    public static final int TAB_EMP_COMPANY = 3;
    public static final String EXTRA_TAB = "main_extra_tab";
    private static final String STATE_TAB = "main_state_tab";
    private static final String STATE_SESSION = "main_state_session";

    // Giữ thứ tự tab của TV3. Hai màn TV4 bổ sung ở cuối để các chỉ số cũ vẫn dùng được.
    private static final String[][] CANDIDATE_TABS = {
            {"Việc làm", "com.jobmap.job.JobListFragment"},
            {"Gần bạn", "com.jobmap.map.NearbyFragment"},
            {"Yêu thích", "com.jobmap.favorite.FavoriteFragment"},
            {"Thông báo", "com.jobmap.notification.NotificationFragment"},
            {"Hồ sơ", "com.jobmap.profile.ProfileFragment"},
            {"Đơn ứng tuyển", "com.jobmap.application.ApplicationFragment"},
            {"Việc gợi ý", "com.jobmap.ai.RecommendFragment"}
    };
    private static final String[][] EMPLOYER_TABS = {
            {"Trang chủ", "com.jobmap.employer.HomeFragment"},
            {"Tin tuyển", "com.jobmap.employer.MyJobsFragment"},
            {"Ứng viên", "com.jobmap.employer.ApplicantListFragment"},
            {"Công ty", "com.jobmap.employer.CompanyProfileFragment"}
    };

    private String renderedSession;
    private String[][] tabs;
    private LinearLayout sharedBar;
    private int currentTab = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);
        SystemBarInsets.applyTo(this);
        JobMapNotifications.createChannel(this);

        renderedSession = readSessionKey();
        boolean restore = savedInstanceState != null
                && renderedSession.equals(savedInstanceState.getString(STATE_SESSION));
        if (SessionManager.isLoggedIn(this)) {
            installSharedTabs();
            if (restore) {
                currentTab = savedInstanceState.getInt(STATE_TAB, 0);
                highlightTab();
            } else {
                showTab(getIntent().getIntExtra(EXTRA_TAB, SessionManager.isEmployer(this) ? 0 : 5));
            }
        } else {
            // Chế độ độc lập vẫn mở được cả năm màn khi TV1 chưa bàn giao đăng nhập.
            findViewById(R.id.btnApplications).setOnClickListener(v -> openFragment(new ApplicationFragment()));
            findViewById(R.id.btnNotifications).setOnClickListener(v -> openFragment(new NotificationFragment()));
            findViewById(R.id.btnRecommend).setOnClickListener(v -> openFragment(new RecommendFragment()));
            if (!restore) {
                openFragment(new ApplicationFragment());
            }
        }
        if (savedInstanceState == null) {
            JobMapMessagingService.requestCurrentToken();
            requestNotificationPermission();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!renderedSession.equals(readSessionKey())) {
            recreate();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SESSION, renderedSession);
        outState.putInt(STATE_TAB, currentTab);
    }

    private String readSessionKey() {
        return SessionManager.getRole(this) + ":" + SessionManager.getUserId(this);
    }

    private void installSharedTabs() {
        findViewById(R.id.demo_bottom_bar).setVisibility(View.GONE);
        sharedBar = findViewById(R.id.main_bottom_bar);
        sharedBar.setVisibility(View.VISIBLE);
        tabs = SessionManager.isEmployer(this) ? EMPLOYER_TABS : CANDIDATE_TABS;
        for (int index = 0; index < tabs.length; index++) {
            int tabIndex = index;
            TextView tab = new TextView(this);
            tab.setText(tabs[index][0]);
            tab.setTextSize(11);
            tab.setGravity(Gravity.CENTER);
            tab.setFocusable(true);
            tab.setOnClickListener(view -> showTab(tabIndex));
            sharedBar.addView(tab, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        }
    }

    public void showTab(int index) {
        if (tabs == null) {
            return;
        }
        int selected = index < 0 || index >= tabs.length ? 0 : index;
        if (selected != currentTab) {
            String[] tab = tabs[selected];
            openFragment(createSharedFragment(tab[1], tab[0]));
            currentTab = selected;
            highlightTab();
        }
    }

    private void highlightTab() {
        for (int index = 0; index < sharedBar.getChildCount(); index++) {
            boolean selected = index == currentTab;
            TextView tab = (TextView) sharedBar.getChildAt(index);
            tab.setSelected(selected);
            tab.setTypeface(null, selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    private Fragment createSharedFragment(String className, String label) {
        try {
            return getSupportFragmentManager().getFragmentFactory().instantiate(getClassLoader(), className);
        } catch (Fragment.InstantiationException missingModule) {
            // TV3 dùng màn dự phòng cho các tab có source chưa được ghép.
            MissingModuleFragment fragment = new MissingModuleFragment();
            Bundle args = new Bundle();
            args.putString("label", label);
            fragment.setArguments(args);
            return fragment;
        }
    }

    public static class MissingModuleFragment extends Fragment {
        @Override
        public View onCreateView(android.view.LayoutInflater inflater, android.view.ViewGroup container, Bundle state) {
            TextView title = new TextView(requireContext());
            title.setGravity(Gravity.CENTER);
            title.setText("Chưa có module: " + requireArguments().getString("label"));
            return title;
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }

        // Chỉ hỏi một lần. Nếu đã từ chối, người dùng có thể bật lại trong cài đặt Android.
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        if (!preferences.getBoolean(NOTIFICATION_PERMISSION_ASKED, false)) {
            preferences.edit().putBoolean(NOTIFICATION_PERMISSION_ASKED, true).apply();
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_POST_NOTIFICATIONS);
        }
    }

    // Hàm dùng chung để chuyển Fragment
    private void openFragment(Fragment fragment) {
        FragmentManager manager = getSupportFragmentManager();
        // Khi đổi tab, bỏ form đang mở của tab cũ để nút Back không khôi phục sai màn.
        if (manager.getBackStackEntryCount() > 0) {
            manager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }
        manager
                .beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }
}
