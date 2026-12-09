#include <sstream>
#include <streambuf>

struct ThrowBuf : std::streambuf {
protected:
    int_type underflow() { throw 1; }
};

int main() {
    ThrowBuf buf;
    std::istream is(&buf);
    char c = 0;
    is.get(c);
    return (is.rdstate() & std::ios_base::badbit) ? 0 : 1;
}
