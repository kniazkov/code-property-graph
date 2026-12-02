#include <cassert>

int main() {
    double value = 2.5;
    int truncated = static_cast<int>(value);
    assert(truncated == 2);
    return 0;
}
