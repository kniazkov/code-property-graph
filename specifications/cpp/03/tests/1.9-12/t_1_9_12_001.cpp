#include <cassert>

struct S {
    int value;
    explicit S(int v) : value(v) {}
};

int main() {
    S object(3);
    assert(object.value == 3);
    return 0;
}
