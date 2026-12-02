#include <cassert>
#include <climits>

int main() {
    int negative = -1;
    unsigned int wrapped = negative;
    assert(wrapped == UINT_MAX);
    unsigned int plain = 3;
    assert(plain == 3u);
    return 0;
}
