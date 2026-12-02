#include <cassert>

int main() {
    int truncated = static_cast<int>(2.5);
    assert(truncated == 2);
    return 0;
}
