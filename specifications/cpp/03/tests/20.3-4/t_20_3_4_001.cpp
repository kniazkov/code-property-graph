#include <cassert>
#include <functional>

struct Un : std::unary_function<int, long> {
    long operator()(int x) const {
        return x;
    }
};

struct Bin : std::binary_function<int, int, long> {
    long operator()(int x, int y) const {
        return x + y;
    }
};

int main() {
    Un::argument_type a = 1;
    Un::result_type r = 2;
    Bin::first_argument_type f = 3;
    Bin::second_argument_type s = 4;
    Bin::result_type br = 5;
    assert(a == 1 && r == 2 && f == 3 && s == 4 && br == 5);
    return 0;
}
