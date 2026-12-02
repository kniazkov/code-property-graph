#include <cassert>

int main() {
    int truncated = static_cast<int>(3.9);
    assert(truncated == 3);
    return 0;
}
