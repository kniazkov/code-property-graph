#include <cassert>

int main() {
    const int value = 1;
    const int& reference = value;
    int& plain = const_cast<int&>(reference);
    assert(&plain == &value);
    return 0;
}
