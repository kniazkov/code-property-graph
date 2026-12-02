#include <cassert>

struct Number {
    operator int() const { return 2; }
};

int main() {
    Number number;
    int sum = number + 1;
    assert(sum == 3);
    return 0;
}
