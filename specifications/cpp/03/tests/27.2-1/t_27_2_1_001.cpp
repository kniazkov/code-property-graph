#include <iosfwd>
#include <iostream>

int main() {
    std::ios* p = &std::cout;
    (void)p;
    return 0;
}
