#include <cassert>
#include <functional>

int inc(int x) {
    return x + 1;
}

int add(int x, int y) {
    return x + y;
}

int main() {
    assert(std::ptr_fun(inc)(1) == 2);
    assert(std::ptr_fun(add)(2, 3) == 5);
    return 0;
}
