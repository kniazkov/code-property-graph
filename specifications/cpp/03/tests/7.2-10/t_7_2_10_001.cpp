#include <cassert>

class X {
public:
    enum direction { left = 'l', right = 'r' };
};

int main() {
    X::direction d = X::left;
    assert(d == X::left);
    return 0;
}
