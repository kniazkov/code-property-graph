#include <ostream>
#include <streambuf>

struct ThrowBuf : std::streambuf {
protected:
    int_type overflow(int_type) { throw 1; }
};

int main() {
    ThrowBuf buf;
    std::ostream os(&buf);
    os.put('x');
    return (os.rdstate() & std::ios_base::badbit) ? 0 : 1;
}
