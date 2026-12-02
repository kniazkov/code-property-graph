#include <cstddef>
#include <cstdlib>

void operator delete(void* p) {
    std::free(p);
}

int main() {
    return 0;
}
