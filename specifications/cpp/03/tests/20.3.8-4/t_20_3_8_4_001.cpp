#include <cassert>
#include <functional>

struct X {
    int f() {
        return 7;
    }
};

int main() {
    X x;
    assert(std::mem_fun(&X::f)(&x) == 7);
    return 0;
}
