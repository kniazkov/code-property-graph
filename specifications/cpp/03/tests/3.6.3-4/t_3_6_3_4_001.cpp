#include <cstdlib>

void fail_fast() {
    std::abort();
}

int main() {
    (void)&fail_fast;
    return 0;
}
