#include <cassert>

int main() {
    int truncated = (int)3.9;
    assert(truncated == 3);
    return 0;
}
