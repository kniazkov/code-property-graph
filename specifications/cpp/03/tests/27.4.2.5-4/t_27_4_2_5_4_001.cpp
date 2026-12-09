#include <iostream>

int main() {
    void*& a = std::cout.pword(0);
    int x = 5;
    a = &x;
    void*& b = std::cout.pword(0);
    return (b == &x) ? 0 : 1;
}
