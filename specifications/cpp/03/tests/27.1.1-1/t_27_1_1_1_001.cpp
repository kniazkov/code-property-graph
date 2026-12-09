#include <iostream>
#include <locale>

int main() {
    std::cout.imbue(std::locale::classic());
    return 0;
}
