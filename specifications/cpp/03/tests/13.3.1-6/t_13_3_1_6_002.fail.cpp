struct T { T(); };
struct C : T { C(int); };

int main() {
    T a = 1;
    return 0;
}
