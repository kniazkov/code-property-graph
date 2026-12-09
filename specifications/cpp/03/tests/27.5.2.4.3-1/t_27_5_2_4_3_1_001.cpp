#include <streambuf>

struct B : std::streambuf {
protected:
    std::streamsize showmanyc() { return 5; }
};

int main() {
    B b;
    return (b.in_avail() == 5) ? 0 : 1;
}
