#include <cassert>
#include <functional>

int main() {
    std::unary_function<int, long>::argument_type a = 1;
    std::unary_function<int, long>::result_type r = 2;
    std::binary_function<int, int, long>::first_argument_type f = 3;
    std::binary_function<int, int, long>::second_argument_type s = 4;
    std::binary_function<int, int, long>::result_type br = 5;
    assert(a == 1 && r == 2 && f == 3 && s == 4 && br == 5);
    return 0;
}
