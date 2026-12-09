#include <iostream>

int main() {
    long& a = std::cout.iword(0);
    a = 42;
    long& b = std::cout.iword(0);
    return (b == 42) ? 0 : 1;
}
