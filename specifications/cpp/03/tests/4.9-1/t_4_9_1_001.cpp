#include <cassert>

int main() {
    double positive = 3.9;
    double negative = -3.9;
    assert(static_cast<int>(positive) == 3);
    assert(static_cast<int>(negative) == -3);
    return 0;
}
