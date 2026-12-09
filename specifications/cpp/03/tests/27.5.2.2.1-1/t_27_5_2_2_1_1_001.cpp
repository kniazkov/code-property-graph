#include <locale>
#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    std::locale loc = std::locale::classic();
    b.pubimbue(loc);
    return (b.getloc() == loc) ? 0 : 1;
}
