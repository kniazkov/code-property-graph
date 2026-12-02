#include <cassert>

int main() {
    int value = 1;
    int& reference = value;
    int& same = reinterpret_cast<int&>(reference);
    assert(&same == &reference);
    return 0;
}
