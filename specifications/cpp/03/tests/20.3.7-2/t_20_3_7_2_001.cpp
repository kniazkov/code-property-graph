#include <cassert>
#include <functional>

int inc(int x) {
    return x + 1;
}

int main() {
    std::pointer_to_unary_function<int, int> f(inc);
    assert(f(1) == 2);
    return 0;
}
