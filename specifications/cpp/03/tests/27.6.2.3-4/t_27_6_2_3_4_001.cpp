#include <ostream>
#include <streambuf>

struct CountBuf : std::streambuf {
    int syncs;
    CountBuf() : syncs(0) {}
protected:
    int sync() { ++syncs; return 0; }
};

int main() {
    CountBuf buf;
    std::ostream os(&buf);
    os.setf(std::ios_base::unitbuf);
    {
        std::ostream::sentry s(os);
    }
    return (buf.syncs >= 1) ? 0 : 1;
}
