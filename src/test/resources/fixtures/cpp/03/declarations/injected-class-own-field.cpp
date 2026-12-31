struct S; struct S { S bad; const S cv; S badArray[2]; typedef S A; A alias; S* p; S& r; static S staticValue; }; S after; struct Other; struct Holder { Other unrelated; };
