#!/usr/bin/env bash
# Finds placeholder content from the screenshots inside an app project.
# Usage: sh scripts/check-no-sample-data.sh, from the project folder. Test folders are skipped.
set -u
dir="${1:-.}"
[ -d "$dir" ] || { echo "Folder not found: $dir"; exit 2; }
names='Omar|Al Harthy|Sara Al Amri|Khalid Al Zahrani|Yousef Darwish|Mariam Adel|Noura|Faisal|Reem|Hail Coffee|Tareeq Fuel|Rimal Store|Bustan Market|Noor Electric|Wadi Water|Barq Fiber|Sahab Mobile|Rawabi Bank|Diwan Grill|KNZ-482|Silver sedan'
arabic='عمر الحارثي|سارة العمري|خالد الزهراني|يوسف درويش|مريم عادل|نورة|فيصل|مقهى حائل|محطة طريق|متجر رمال|سوق البستان|نور للكهرباء|وادي للمياه|برق فايبر|سحاب للاتصالات|بنك الروابي|مشاوي الديوان'
numbers='24,?860\.?50|2486050|6,?120\.00|14,?200\.00|50 000 0142|1000000000|[^0-9]7305[^0-9]|SAR [0-9$%{]|ر\.س'
fake='(mock|fake|dummy|sample)(Data|Repository|Transactions?|User|Accounts?|Contacts?|Bills?|Goals?)|Lorem|Random\.next|TODO\("'
found=0
for p in "$names" "$arabic" "$numbers" "$fake"; do
  if grep -rnE --include='*.kt' --include='*.java' --include='*.xml' --include='*.json' \
      --exclude-dir=build --exclude-dir=.gradle --exclude-dir=.idea --exclude-dir=test --exclude-dir=commonTest --exclude-dir=androidHostTest --exclude-dir=androidDeviceTest --exclude-dir=iosTest \
      --exclude-dir=kanz-handoff -e "$p" "$dir"; then found=1; fi
done
if [ "$found" = 1 ]; then echo; echo "Placeholder content found. Replace it with stored data."; exit 1; fi
echo "Clean: no placeholder content found."
