#include <iostream>

int main() {
    char c = std::cout.widen('A');
    return (c == 'A') ? 0 : 1;
}
