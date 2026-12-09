#include <locale>
#include <streambuf>

struct B : std::streambuf {
    int calls;
    B() : calls(0) {}
protected:
    void imbue(const std::locale&) { ++calls; }
};

int main() {
    B b;
    b.pubimbue(std::locale::classic());
    return (b.calls == 1) ? 0 : 1;
}
