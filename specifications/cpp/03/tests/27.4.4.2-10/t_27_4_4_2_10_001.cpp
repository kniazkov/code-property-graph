#include <iostream>

int main() {
    char c = std::cout.narrow('A', '?');
    return (c == 'A') ? 0 : 1;
}
