package com.example.glasslauncher.jarvis

import java.util.Base64

/**
 * What Jarvis comes with. It was learned from made-up owners on a test bench (docs/JARVIS.md), so there is nobody's life in it. He cannot write here: this is part of the
 * app, and Android refuses an app whose code was changed.
 */
internal object Schooling {
    /** Percent used in each hour, how often the charger is taken in each, and how much more often when it is low. */
    val average = Factory(
        floatArrayOf(2.5841f, 1.7813f, 1.1874f, 0.8892f, 0.7929f, 1.0097f, 1.9041f, 2.9017f, 3.4374f, 3.7168f, 3.8561f, 3.9211f, 3.9029f, 3.8266f, 3.7843f, 3.8666f, 3.8570f, 3.9396f, 3.9979f, 4.0732f, 4.0787f, 4.0189f, 3.7671f, 3.3298f),
        floatArrayOf(0.3717f, 0.2820f, 0.1488f, 0.0688f, 0.0202f, 0.0102f, 0.0169f, 0.0227f, 0.0245f, 0.0211f, 0.0197f, 0.0192f, 0.0199f, 0.0203f, 0.0214f, 0.0318f, 0.0437f, 0.0619f, 0.0683f, 0.0778f, 0.0886f, 0.1128f, 0.1961f, 0.3114f),
        floatArrayOf(5.6212f, 4.5823f, 3.3414f, 2.0478f, 0.8068f, 0.4382f)
    )

    /** Whether the battery will last. */
    val battery: Net by lazy {
        net(
            "SlJWMQAAAA4AAAAUAAAAAjyvuTQ9BdqJvYe2E7yCKBg9ej7hvVzR8jxJcwE8FPTXu2otqbynKCk9tfYdPGLKXLyCMyy8jBy8vDMYfD27Wi+/+nqTvoweYT4LAfE/OVgJvtG2DD52Lle8yaG1vw1q3D" +
            "722NI9hFWLvjjrjD3EdYs+rZrcv4SVvr6hYH+/LE5rPOLouT6Q5nQ/MHiev4ov7r70K7g+EacZv49W975cI/M+pCTtPsoDoD2dFsQ8rS5sP0vKMb81bHY9vYg+Pm/R2j4JdPO8pjU1Pz45Qz+JATe8" +
            "h8bzP0nGkj8LGWw+PaHEvqB/6L+aUPK+gv1Dvshr8D6lq90+e24ePVPvEj1YcUk/6OUUPuno170fGta+r0PQPif4gT8f63G+ijC5vvcMzD1e3g0/Jruwv1Sa7LyB3z+9GVcPPU2llLsq3LO9i3NOPT" +
            "wtbbx9qo08Z4mDPEff9Dxe45y9y88NvEmhYzw201Y8opQQvAxzOT5gtMw+hyuavl9GHr4hqjy+j000vm1bbj54//Q/OSktPv5FUj74cf6+nE/fPxdpg75dwFA+g4O7viugDr+LGwg+JGuyvm5vuj0B" +
            "ty4+teOEvmux/77W7vY9FECfPxaR9z6tRpC/f/QKPmBEaL6OBKy/JhBpPWOz/r8McTQ/M69cPhQfB715wk4/Xu40vSZn1L+/TRs96VYGv85CYL9zSnI+lK3LPs33Wr6PpkU+8kFuP1J/oL/niBu+5e" +
            "btvE2/iL2RL3w/HS/7PkxzkT6vRF2+hD9OvlBX+b80zgg/Eu1KvoGiqj3PhHa+Ku5tvkWgjD49qqY/i/DzPVxVjjxVbFa+/hFZvpWDdD+GDre+Sp4qP4AgFD7NvsW/LkdfvUYkXr+a00G9o2U8P3Mq" +
            "HjuVRs88nYY+PThaBD23z4M9pwBsvJfS27xATx+9EcxuPCGW9zvlQ5I8in3lvMf0Urz2eOs9L8QkOkcR1jxNjck8RGymvWrGvjwnzHE9TrAMvUeqEjwujd44+4EevDWDDLxPrIM9znSYPESN+LzT0G" +
            "a8iHXku/gp1b3X3ck+KgjTuz+TOj7HuYg/ktKZvzCUsb4LuXG9n05aPkU88D8VQaG+JLQcvuk6275eCZM+9dWlPj97wrwcXde8QP94vR1qr72nyG+9JBEhPD9o0TzEptA9AFvTvHFUT7w2oms9BY0c" +
            "PKUToDzhsee9GFGRvA7/UT95Zca/FYLMvRS+Lr1dtmK+OnkRv2Pv4j5prww9vb1Gvz/nS74xhdq/EyJFvlm3ej5pAiK9ZykhPvbn/L1D3ec8XQctPS6uCTygmMg8ARHKPIXl4TxxgrA7C43HusT0zr" +
            "vDer482nknvIKVhjyJGne9UITKu+qDeb9cfl6/TOjQvSOhYj4OyQY+fCqePor/YT8422m+rvDTvrsP1L6fnaW/I4G1vn277z6U8R+8b8bgPyOJ7b5y09e+/wmCvvxUTT5Cxfq/Agn4PgW9Tz9G59u+" +
            "L2x7PowhZz9GoLc+TWxYvpPL6j/gSDE+hJ2YPrl+Rb6IgcK/B83nvw8h776bfGM+tkzvPbhbBT9uNMo+lnUQPp8wdT4l0v6+593/vq41Wj6B7H8/wR4lPw/prLy/U06+2kC8Plm7Mj6phbY+3f2kvD" +
            "5PYD27924+M9naPwnsIj7imyy/BLvRO630ZTpH/H0+g9vZu/GUwr6Oazu7JWNkPoqF/j7QTIs+ZYrgPQuDhLyep7o+0qpVvkX/Kr7K1KS+oHyOvElb7716jvW+F+PTvwtRzb7MxME+8dYNvNKtUjrc" +
            "1xy+p8X8PGtSfT7COru8DYkovp8sf76xsYi+iS3OvIDFaD5mvyU+uZc7PgVpl74Zf3o9N6kevpmJ0r5Lbtw99feuPgrrnz4U9p295I85Plmcmj60NwS9XpqNvma/A765lzm+BWl5Phl/X703qUk+mY" +
            "qdPktubr3197q+CuuKvhT2lj3kjyC+WZyivrQ27z1emrk="
        )
    }

    /** How a message will be taken. */
    val manners: Net by lazy {
        net(
            "SlJWMQAAABsAAAAYAAAABD0/C2K9RuUkAOwnBABw0tiAo20Mvq9vKb3yS7++nhxBvRSveb3ctwY9m5alPXgS4z2TcN09PhOqPUgN5L4014o9gOXQPOD/hb6n36i+pRjnvcxMdz6DVdQ+LciUPjlyj7" +
            "6OItm+M31Nvk2wzzzmZMM/IfY4vgWP+QAE5B2BIwRGASAQFzwKI/k9j8ntvkJ/9z2g/sI+idOGvlkc5D4NUfe9jaWGPejKRz3ttxi+KcjmPfSStD6kEpM/P861PNy2ab3I+4E944wgvP/gdb7xc1M9" +
            "7ocsvlTpP76G++I9I1APPaWFPr1M4h4AArygAFaPj4E3M4Q+SCjVvab9pb1mNpQ+6QA+viVAS77g4ke9zL8+vQIdTr1PLzO+FrLLPbmJTj6DrpI9t6G5vyDKPj0ZvyI+Yyqxv56l4b6XIhI9ohvHvj" +
            "wCk71Gvqo+PGJrvPAYADxchPe9xIITgEOZw4EIOn8A+fz1Pc5U+73O6J89yMX1vgzPETyI9Zy9Y5nIPJksSL5mb7i90kPxPqG4B72+ue87zB9iPtT0OD6gEXo9Nk7IvGfCkj6wmOm9ELeHvkb8ij2Z" +
            "auy+sd1Pvjmgk75DcVE7oB/RPVl3u4EKs0AAQJo8ARRXAL2lzCc+yXfUvIwaiD3pVpY+v+invgFuIj3mLrM+IRYsvgCl3r7okiG7q9UAPZjgFb4tSvS/Db3ovHKI9z4PPNs9r2dsPT1OyT1sp4S+7b" +
            "XLPiE1ej4cKI28JtC4PhDvsL4YL4CAbRLigJv6nAB1ZEC+tlS2PXbtVzywyoG+X5fhPkvj174RsMq+AYzJvpH2/z7NImA+bvNGOtzef76cufQ+PzQbPYmGdb6ZVNY94NHAP3Ga+z6SD4u/SmWQPtxR" +
            "T73tX5Q9pfgXPcA79j4DqTs8StefgQ0b1oAaQLGBQIjYvXDYLr3jV5C9auN9PXhALz480XU9jv8WPbb6HbydNkw96ekWvJfeEL3pFUG9IgJTPghrx730aOG8asEwvSiAtT2e0nU86EZLPk52R72kdf" +
            "a84gJzvaLJfL3ySjk+O0KmvhEYV4AVK2IArcCmgDA1rbwQtEY8tzhmPjGtrr4c14E8mfQYvmP6U7y0Mbk7t6t7PixGpj3n8SS+OeczPIckSz2pHfW97YscvjMLL72/mjs+QLyLvaBqOj5PWPW9EH5G" +
            "PjWlUb0U0bk9vII4PFaj0j4DozQAThzdgESP34C4+bi+ijU+Pd2x8D0XIlm+F6ccvbaJij5D9qE97PUlvOVYfj2hk80+oItDviJRRL3/pkC9gHRpPpzmiD6Cx0M977SVP0U64D7TUFO+hvULvhCrRD" +
            "0m4Ge+IZeAvbHmyr46LVu+tBGMgCl3FQCPK7aAQSo7PPX/RTyZtkM9Ok26PrUGQr8A2UG+kqL5vViZur4HF5O9En39vjgRuj1vgUK9uBs8vZD/Vz5+aLS98PBXvvIUy74RC709h6taPpEADrzzIHm+" +
            "p0nevqIzcT3n6be9Acjrvo82eYCKMiKBLutogKOs5ruLRy89gTe8vjM1eD0oJNm+hQ0+vV6dYT2JQty78x/UPofHdL8jUik++wGIPO0JrL0m3Y++BZaOPpv8Rr6bQGC+20rCPYUgLz7zJ7c+r5Bivq" +
            "QrU74Xbr0+TS2ovoSi7zxeIrcAsxEIgREcjAEt2RI+meHAvnRxrD1eQ+U+uoTNPSnHBbvaOmS9pNMVPkMmx75BwXa+C1ttvfRGaT21ecm+VSuQPp2gCz3yiwu/FU4RPgl1LL3rrxQ/Ppgmvo7TPL6q" +
            "NIa+lj+XPiuke75lkKq+KHoqADsb94E4cCSBGBZaPo7PS72Wpqa+pvP2vbc/s78BdQK+CrbuveqEVb4zyqu+OAYNPQWqwr4ormq9HXmavZzzhT5k1IA9N0ssvjd/7b8SfGI9x/BBPrPOvT4l5Xm+jA" +
            "dUvrg5175Uz0I+C0GwvUBEMIE3OPMAkC7DABlqJD2Ljnk94uf2PcJEnr1+N1g+tW5yuwLBvb2ImLs9tE4rPkGDyT3fafU+jCzDvEMk/r5baZg+gnKdPjnkLD6QzmG8O/aqvdNDwr6b8/Q+HR2hPed1" +
            "b72ZF829EiHWO/sLer2gwL0BBA99gOjTZIExf+69ZXRwveL0hbx0Idq89jyePgaRfb54sRK+gz2+PE6rPD4dZQ++bOpYPgc51r3FDMK+mdJiPiX3Ib46A0E+rbJEPa4lDbxHgTc+PzEWvsWCQ73IYc" +
            "69b+4APwdBw76jeKq9wJpQAKERWwAaR70BI98Bvs9S4L2uJw0+Z7ljPkLz/z4usHQ999yyvnyo9j21GsO+DXoQPK2FAryRXlS+YW1SvjSE2T9FCpi+uxUvPRe9nj8hiDw+tT1kvuTJz7278Ku+BjAq" +
            "Pa/WxbzlBiW80mCsPWTCvoC/pOIAWslUgRmxaD6+GQ09R54tPQ4mxzy4+le+Y95JPgXqRb0gcv2+HI3pPeyOC77ZGAS+JEsWPpQ8qj4lD2M+t5AHvYgivT+B0Rg/PTb/PgBOsz+uz+G+xsZgvkGg7j" +
            "8j/jI9bTBsvsxc2763MrYBACj4gRjVroBAKTu+lw4WvqdAKr7xZg2+iF/tvutibj2Yy2q+mMZVPaiXT72NSau+BkCOvZKPqTynNZW+aCCmP3Fn/b65Zj8/XubPP7iVFz7aObo+p9XEvSLF/D6Qi5k+" +
            "Kp3ZvtHaR74fqrS+dz5FABZ2OgAU1xOApwMvPo9JBT4h02W9zH3ePk5S0L2E91g+4FiaPrUGfLyYrze8+DzVPxoJMj1taVm9dYaKvVN/7z8xtui9nk2Fvf7V7z8dSZM+Yclzvc9cY73N4ny8fw5xvu" +
            "U3Mb2kSqs9p9B5PfxY5IBEDRuAT7M6gR+opD3QL3U+H0CHPcUAZD2kwxc+UwqZPis+BD29Y9Q8WkeoPCubKr7XGRQ+M9kBvZp4yT5x/r89noRfPSZtzjtNpLc9xhYjPh6PDD24DHo+KO3+vPmh3r3M" +
            "z5++n+OHvmcsUL6MXvIBMbrGgK2WwIEWGiC+CIAbvd13SL35gka9HxYfvfHfUz5NfNa+jDXHvCqMCT3TBtA+ig9OviT4dL2TjsG9y+/WvIDpvb136Sa9ILYxPpR5ez1TdgC+Bh/CvY9T8b3kNVS+dA" +
            "pOvqXW/js0TOy+Gxn4gM7f2ACbVJ8AqNBbPdc6d74Uvvm+YFI4vXOb3r5O8Ck+rm4AvSUbrr01X8o9lrr6vemdDj2Vpho88jZ+vkYBd78BmHI9WSTNvKcsN76T+qQ8eK12PoC8t71FjPa+FKH2PYq1" +
            "MzzHI6I+XH0QvToK5wEMmeCAKs59gTczcL48aVQ9WAnnPa6/8bzKUaQ+JPkSPQqZdD2eq6U+BJBSvcA5Tj490wW9of2JPdhy1z5yLDA+YVyAPbbtQz6B46U+QNnjvjYdk76sWOu+S0IpPWmgF7zvDf" +
            "O9lPpIvgifAr53NxyBEoj+AHKIsQEL0Aw+R2ItvOP6tb072h86kDj9PSawGD6EvWE9ugPoPcJFFb6HIIE+U9sCPqGrZ726z429wcmTP0BY2768Lf85gyfGPrhXaz3lNa6+mNpyO95HKrwoJby+kclv" +
            "vguAzL1axM49ggNBvjvEZD2KJ+69KLOpPd0N0L1TiFG9ehHFPTzYSr2vTye+GYrIveh0lL33ZHo9YkX5PLZvaz3DIl++XyJoPuNK6T5T7z69R9g2vMypbL2x4zs+BAwUPbZbIL1fvVy9iPtGO7EaQT" +
            "1tmPy8DqCkPUTHh70m8qG9O1F4vaoVhLyNoHQ8Ct/IPA+YvzzmtVK77ms6PUVE+T2Bp849HS3TPigNXb2YmLC9gTzCvSr8PL3fy1u9p4oePb3UxrqTcJQ9tFVqu+FQvL0hJLo+gQpNvV+boz3Yl+y9" +
            "4x6evQL+yL1BMWu9lUIKPZ3K1D4w+O49jZuDPD6soDtZqGo9duItvk1XOz6RQQK+5371vkY4cb23r5S9x42VvVfKQLxlD329Uqd5PfJbhj4cLOG+Y4iLPdAXCL4Ix44+P3afvfTLdLzg5dK80cgEvf" +
            "75pT5yp8A+u8muPi3WhD4v6BO+TBVjvbPrpb4lMpA9lwT6vqtrp76JOCi9gMP2Pmi+1D2p7re+ZSLpvhnYjb44N+49IXRkO6m53gAAAAAAAAAAAAAAAL3UZEY9gUd3PZija71tss894rXjPjvG9Lua" +
            "Mae9N5p2PRy3rT6QbJk9xZXYvZcY7D4gLrE+vLTVvgIU5D4rWD4/K2ctPoimTjmZS4S9QUySvXR84D2/b9Q9S4pSPWxvRgAAAAAAAAAAAAAAAD35KtU9ObZWvQ7c9T2Uq6m9c18CvX+csz2EV4q8fa" +
            "7wPAdz3L2/rl89I+YovCP1wbyUA5K+TDWvPTWQ4D3DrRO+wdiEvkT8TL4I4U6+HztsvHotGT25LAU9W7RnPQBTDgAAAAAAAAAAAAAAAD5U4Na8JmbOvSXwVj4VQ0m+L0lJvjL6uz0DMQ09d6GSvUj3" +
            "qL4xhsC9lV2JPj4nwL2imY6+c9hcPbOGJL4o9RG/Z6QIvodjlT4NmrM+efDXvF+Yf71SgLi+QhMqvi2qTwAAAAAAAAAAAAAAAL56xK2+LUf9vZcyp75wfn+9K5WZvgdRq7wV4VU9A1I6vOsnVb5a/1" +
            "W9+Sb4vccvHr4piz6/AfIYPlNc0b6cfPo+n7BDvInnkb2thOu9lhGLPm3/bL45J+8="
        )
    }

    private fun net(text: String) = Net.load(Base64.getDecoder().decode(text))!!
}
