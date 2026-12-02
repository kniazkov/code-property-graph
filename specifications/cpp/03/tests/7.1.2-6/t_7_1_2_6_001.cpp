#include <cassert>

struct A {
    explicit A(int) {}
};

int main() {
    A a(1);
    (void)a;
    return 0;
}
