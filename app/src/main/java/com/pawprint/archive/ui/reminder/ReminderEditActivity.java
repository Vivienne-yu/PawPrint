package com.pawprint.archive.ui.reminder;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.pawprint.archive.R;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.Reminder;
import com.pawprint.archive.databinding.ActivityReminderEditBinding;
import com.pawprint.archive.service.ReminderService;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 新建 / 编辑提醒页（对应教材 2.3.5 RadioButton/CheckBox + 2.5 DatePickerDialog/TimePickerDialog）。
 */
public class ReminderEditActivity extends AppCompatActivity {

    public static final String EXTRA_REMINDER_ID = "extra_reminder_id";

    private ActivityReminderEditBinding binding;
    private SessionManager session;
    private PetDao petDao;
    private ReminderDao reminderDao;

    private final List<Pet> ownerPets = new ArrayList<>();
    private final Calendar targetTime = Calendar.getInstance();
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.CHINA);

    private long editingId = -1L;
    private Reminder editingReminder;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityReminderEditBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        session = new SessionManager(this);
        petDao = new PetDao(this);
        reminderDao = new ReminderDao(this);
        editingId = getIntent().getLongExtra(EXTRA_REMINDER_ID, -1L);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setTitle(editingId > 0
                ? R.string.reminder_edit_title_update
                : R.string.reminder_edit_title_new);

        // 默认设定为明天 09:00
        setTomorrowNineAm();

        binding.btnQuickTomorrow.setOnClickListener(v -> {
            setTomorrowNineAm();
            renderDateTime();
        });
        binding.btnQuickOneMin.setOnClickListener(v -> {
            targetTime.setTimeInMillis(System.currentTimeMillis() + 60_000L);
            renderDateTime();
        });
        binding.inputDate.setOnClickListener(v -> showDatePicker());
        binding.inputTime.setOnClickListener(v -> showTimePicker());
        binding.cbRepeat.setOnCheckedChangeListener((buttonView, isChecked) ->
                binding.boxRepeatDays.setVisibility(isChecked ? View.VISIBLE : View.GONE));
        binding.btnSave.setOnClickListener(v -> saveReminder());

        loadPetsAndOptionalReminder();
    }

    private void setTomorrowNineAm() {
        targetTime.setTimeInMillis(System.currentTimeMillis());
        targetTime.add(Calendar.DAY_OF_MONTH, 1);
        targetTime.set(Calendar.HOUR_OF_DAY, 9);
        targetTime.set(Calendar.MINUTE, 0);
        targetTime.set(Calendar.SECOND, 0);
        targetTime.set(Calendar.MILLISECOND, 0);
    }

    private void renderDateTime() {
        Date d = new Date(targetTime.getTimeInMillis());
        binding.inputDate.setText(dateFmt.format(d));
        binding.inputTime.setText(timeFmt.format(d));
    }

    private void loadPetsAndOptionalReminder() {
        long ownerId = session.userId();
        DbExecutor.run(() -> {
            List<Pet> pets = petDao.queryAllByOwner(ownerId);
            Reminder rem = editingId > 0 ? reminderDao.queryById(editingId) : null;
            return new InitData(pets, rem);
        }, data -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            ownerPets.clear();
            if (data != null && data.pets != null) {
                ownerPets.addAll(data.pets);
            }
            if (ownerPets.isEmpty()) {
                Toast.makeText(this, R.string.reminder_need_pet, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }

            List<String> petNames = new ArrayList<>();
            for (Pet p : ownerPets) {
                petNames.add(p.name + "（" + p.species + "）");
            }
            ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_item, petNames);
            spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            binding.spinnerPet.setAdapter(spinnerAdapter);

            if (data.reminder != null) {
                editingReminder = data.reminder;
                fillForm(data.reminder);
            } else {
                renderDateTime();
            }
        });
    }

    private void fillForm(Reminder rem) {
        for (int i = 0; i < ownerPets.size(); i++) {
            if (ownerPets.get(i).id == rem.petId) {
                binding.spinnerPet.setSelection(i);
                break;
            }
        }
        binding.inputTitle.setText(rem.title);
        targetTime.setTimeInMillis(rem.nextAt);
        renderDateTime();

        switch (rem.type) {
            case Reminder.TYPE_DEWORM:
                binding.rbDeworm.setChecked(true);
                break;
            case Reminder.TYPE_BIRTHDAY:
                binding.rbBirthday.setChecked(true);
                break;
            case Reminder.TYPE_GROOM:
                binding.rbGroom.setChecked(true);
                break;
            case Reminder.TYPE_OTHER:
                binding.rbOther.setChecked(true);
                break;
            default:
                binding.rbVaccine.setChecked(true);
                break;
        }

        if (rem.repeatDays > 0) {
            binding.cbRepeat.setChecked(true);
            binding.inputRepeatDays.setText(String.valueOf(rem.repeatDays));
        }
    }

    private void showDatePicker() {
        new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) -> {
                    targetTime.set(Calendar.YEAR, year);
                    targetTime.set(Calendar.MONTH, month);
                    targetTime.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                    renderDateTime();
                },
                targetTime.get(Calendar.YEAR),
                targetTime.get(Calendar.MONTH),
                targetTime.get(Calendar.DAY_OF_MONTH)
        ).show();
    }

    private void showTimePicker() {
        new TimePickerDialog(
                this,
                (view, hourOfDay, minute) -> {
                    targetTime.set(Calendar.HOUR_OF_DAY, hourOfDay);
                    targetTime.set(Calendar.MINUTE, minute);
                    targetTime.set(Calendar.SECOND, 0);
                    renderDateTime();
                },
                targetTime.get(Calendar.HOUR_OF_DAY),
                targetTime.get(Calendar.MINUTE),
                true
        ).show();
    }

    private void saveReminder() {
        binding.txtError.setVisibility(View.GONE);
        if (ownerPets.isEmpty()) {
            return;
        }

        String title = text(binding.inputTitle.getText());
        if (TextUtils.isEmpty(title)) {
            showError(getString(R.string.reminder_error_title_empty));
            return;
        }

        int repeatDays = 0;
        if (binding.cbRepeat.isChecked()) {
            String daysStr = text(binding.inputRepeatDays.getText());
            try {
                repeatDays = Integer.parseInt(daysStr);
                if (repeatDays <= 0) {
                    showError(getString(R.string.reminder_error_repeat_invalid));
                    return;
                }
            } catch (NumberFormatException e) {
                showError(getString(R.string.reminder_error_repeat_invalid));
                return;
            }
        }

        Pet selectedPet = ownerPets.get(binding.spinnerPet.getSelectedItemPosition());
        Reminder rem = (editingReminder != null) ? editingReminder : new Reminder();
        rem.ownerId = session.userId();
        rem.petId = selectedPet.id;
        rem.type = selectedType();
        rem.title = title;
        rem.nextAt = targetTime.getTimeInMillis();
        rem.repeatDays = repeatDays;
        rem.enabled = true;
        rem.notified = false;

        binding.btnSave.setEnabled(false);
        DbExecutor.run(() -> {
            if (rem.id > 0) {
                return reminderDao.update(rem) > 0 ? rem.id : -1L;
            }
            return reminderDao.insert(rem);
        }, savedId -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            binding.btnSave.setEnabled(true);
            if (savedId != null && savedId > 0) {
                // 保存后立即启动提醒检查服务，保证到点发出通知
                ReminderService.startMonitoring(this);
                Toast.makeText(this, R.string.reminder_saved, Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK);
                finish();
            }
        });
    }

    private int selectedType() {
        int id = binding.rgType.getCheckedRadioButtonId();
        if (id == R.id.rb_deworm) {
            return Reminder.TYPE_DEWORM;
        }
        if (id == R.id.rb_birthday) {
            return Reminder.TYPE_BIRTHDAY;
        }
        if (id == R.id.rb_groom) {
            return Reminder.TYPE_GROOM;
        }
        if (id == R.id.rb_other) {
            return Reminder.TYPE_OTHER;
        }
        return Reminder.TYPE_VACCINE;
    }

    private void showError(String msg) {
        binding.txtError.setText(msg);
        binding.txtError.setVisibility(View.VISIBLE);
    }

    private static String text(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static final class InitData {
        final List<Pet> pets;
        final Reminder reminder;

        InitData(List<Pet> pets, Reminder reminder) {
            this.pets = pets;
            this.reminder = reminder;
        }
    }
}
