#include <cassert>

int main() {
    unsigned int max = ~0u;
    unsigned int wrapped = max + 1u;
    assert(wrapped == 0u);
    return 0;
}
