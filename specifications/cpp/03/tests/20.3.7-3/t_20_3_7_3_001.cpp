#include <cassert>
#include <functional>

int inc(int x) {
    return x + 1;
}

int main() {
    assert(std::ptr_fun(inc)(4) == 5);
    return 0;
}
