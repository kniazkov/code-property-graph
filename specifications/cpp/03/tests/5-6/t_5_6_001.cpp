#include <cassert>

int main() {
    int original = 5;
    int& alias = original;
    alias = 6;
    assert(original == 6);
    assert(&alias == &original);
    return 0;
}
