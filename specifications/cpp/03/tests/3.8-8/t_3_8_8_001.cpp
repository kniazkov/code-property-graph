#include <new>

struct T {
    int value;
};

struct B {
    int value;
    ~B() { }
};

int main() {
    {
        B b;
        b.value = 1;
        new (&b) T;
        new (&b) B;
    }
    return 0;
}
