#include <locale>
#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    b.pubimbue(std::locale::classic());
    return 0;
}
