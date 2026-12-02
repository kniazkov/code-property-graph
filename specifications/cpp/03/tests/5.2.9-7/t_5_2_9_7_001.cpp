#include <cassert>

enum Choice { first = 0, second = 1 };

int main() {
    Choice value = static_cast<Choice>(1);
    assert(value == second);
    return 0;
}
