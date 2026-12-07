#include <cassert>
#include <functional>

int add(int x, int y) {
    return x + y;
}

int main() {
    std::pointer_to_binary_function<int, int, int> f(add);
    assert(f(2, 3) == 5);
    return 0;
}
