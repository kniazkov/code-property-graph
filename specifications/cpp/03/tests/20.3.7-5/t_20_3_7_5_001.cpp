#include <cassert>
#include <functional>

int add(int x, int y) {
    return x + y;
}

int main() {
    assert(std::ptr_fun(add)(2, 3) == 5);
    return 0;
}
