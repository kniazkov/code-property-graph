#include <locale>
#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    std::locale old = b.getloc();
    std::locale ret = b.pubimbue(std::locale::classic());
    return (ret == old) ? 0 : 1;
}
