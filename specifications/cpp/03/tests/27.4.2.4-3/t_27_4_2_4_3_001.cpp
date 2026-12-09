#include <cstdio>
#include <iostream>

int main() {
    std::ios_base::sync_with_stdio(true);
    std::fputc('x', stdout);
    std::cout << "";
    std::cout.flush();
    return 0;
}
